package com.codevibe.smsgateway.service;

import com.codevibe.smsgateway.api.Dto;
import com.codevibe.smsgateway.config.GatewayProperties;
import com.codevibe.smsgateway.domain.Client;
import com.codevibe.smsgateway.domain.MessageEvent;
import com.codevibe.smsgateway.domain.MessageStatus;
import com.codevibe.smsgateway.domain.SmsMessage;
import com.codevibe.smsgateway.repo.ClientRepository;
import com.codevibe.smsgateway.repo.MessageEventRepository;
import com.codevibe.smsgateway.repo.MessageRepository;
import com.codevibe.smsgateway.util.Hashing;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Posts each message's final status to the client's webhook (FR-15).
 *
 * Final means delivered, failed or expired. A message that was sent but never confirmed as delivered counts as final
 * after a short grace period. Failed posts are retried with a growing delay, then dropped; the client can still read
 * the status with GET /v1/messages/{id}. The body has the status only, never the OTP or the phone number.
 * Each request is signed: X-Gateway-Signature = sha256=HMAC(secret, timestamp + "." + body).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookService {

    private static final int[] BACKOFF_SECONDS = {10, 30, 120, 600, 3600};

    private final MessageRepository messages;
    private final MessageEventRepository events;
    private final ClientRepository clients;
    private final GatewayProperties props;
    private final ObjectMapper mapper;
    private final TransactionTemplate tx;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @Scheduled(fixedDelayString = "${gateway.scheduler-delay-ms:5000}")
    public void deliverDue() {
        Instant now = Instant.now();
        List<String> due = tx.execute(status -> messages.findByStatusInAndWebhookDoneFalse(
                        List.of(MessageStatus.DELIVERED, MessageStatus.FAILED, MessageStatus.EXPIRED, MessageStatus.SENT))
                .stream()
                .filter(m -> isFinal(m, now))
                .filter(m -> m.getWebhookNextAt() == null || !m.getWebhookNextAt().isAfter(now))
                .map(SmsMessage::getId)
                .toList());
        if (due == null) {
            return;
        }
        for (String id : due) {
            try {
                deliver(id);
            } catch (Exception e) {
                log.warn("Webhook delivery for {} failed unexpectedly: {}", id, e.getClass().getSimpleName());
            }
        }
    }

    private boolean isFinal(SmsMessage m, Instant now) {
        if (m.getStatus() != MessageStatus.SENT) {
            return true;
        }
        return m.getSentAt() != null && m.getSentAt().plusSeconds(props.webhookSentGraceSeconds()).isBefore(now);
    }

    private void deliver(String id) throws Exception {
        record Job(SmsMessage message, Client client) {
        }
        Job job = tx.execute(status -> {
            SmsMessage m = messages.findById(id).orElse(null);
            if (m == null || m.isWebhookDone()) {
                return null;
            }
            Client c = clients.findById(m.getClientId()).orElse(null);
            if (c == null || c.getWebhookUrl() == null || c.getWebhookUrl().isBlank()) {
                m.setWebhookDone(true);
                return null;
            }
            return new Job(m, c);
        });
        if (job == null) {
            return;
        }

        String body = mapper.writeValueAsString(Dto.MessageView.of(job.message()));
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String signature = "sha256=" + Hashing.hmacSha256Hex(job.client().getWebhookSecret(), timestamp + "." + body);
        String error = null;
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(job.client().getWebhookUrl()))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header("X-Gateway-Timestamp", timestamp)
                    .header("X-Gateway-Signature", signature)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<Void> res = http.send(req, HttpResponse.BodyHandlers.discarding());
            if (res.statusCode() / 100 != 2) {
                error = "HTTP " + res.statusCode();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        } catch (Exception e) {
            error = e.getClass().getSimpleName();
        }

        String outcome = error;
        tx.executeWithoutResult(status -> messages.findById(id).ifPresent(m -> record(m, outcome)));
    }

    private void record(SmsMessage m, String error) {
        m.setWebhookAttempts(m.getWebhookAttempts() + 1);
        if (error == null) {
            m.setWebhookDone(true);
            events.save(MessageEvent.of(m.getId(), "WEBHOOK_SENT", "attempt " + m.getWebhookAttempts()));
        } else if (m.getWebhookAttempts() >= props.webhookMaxAttempts()) {
            m.setWebhookDone(true);
            events.save(MessageEvent.of(m.getId(), "WEBHOOK_GAVE_UP", error));
            log.warn("Webhook for {} gave up after {} attempts ({})", m.getId(), m.getWebhookAttempts(), error);
        } else {
            int step = Math.min(m.getWebhookAttempts(), BACKOFF_SECONDS.length) - 1;
            m.setWebhookNextAt(Instant.now().plusSeconds(BACKOFF_SECONDS[step]));
            events.save(MessageEvent.of(m.getId(), "WEBHOOK_RETRY", error));
        }
    }
}
