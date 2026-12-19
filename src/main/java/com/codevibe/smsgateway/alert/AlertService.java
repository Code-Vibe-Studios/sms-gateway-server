package com.codevibe.smsgateway.alert;

import com.codevibe.smsgateway.config.GatewayProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * Tells the owner when something needs attention. Always logs; also sends to Telegram and/or email when configured.
 * Messages never contain OTPs or full phone numbers. Sending runs on its own thread so the scheduler never waits.
 */
@Slf4j
@Service
public class AlertService {

    private final GatewayProperties props;
    private final ObjectProvider<JavaMailSender> mailSender;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "alert-sender");
        t.setDaemon(true);
        return t;
    });
    private final AtomicInteger failureStreak = new AtomicInteger();

    public AlertService(GatewayProperties props, ObjectProvider<JavaMailSender> mailSender, ObjectMapper mapper) {
        this.props = props;
        this.mailSender = mailSender;
        this.mapper = mapper;
    }

    /** Called when a message reaches a final status. Alerts once when failures reach the threshold in a row. */
    public void recordOutcome(boolean success, String detail) {
        if (success) {
            failureStreak.set(0);
            return;
        }
        int streak = failureStreak.incrementAndGet();
        if (streak == props.failureStreakAlert()) {
            alert("SMS gateway: " + streak + " messages failed in a row",
                    "The last failure was: " + detail + ". Check the phone: SIM, signal, battery and the app.");
        }
    }

    public void alert(String subject, String body) {
        log.error("ALERT: {} - {}", subject, body);
        executor.execute(() -> {
            sendTelegram(subject, body);
            sendEmail(subject, body);
        });
    }

    public void info(String subject, String body) {
        log.info("{} - {}", subject, body);
        executor.execute(() -> {
            sendTelegram(subject, body);
            sendEmail(subject, body);
        });
    }

    private void sendTelegram(String subject, String body) {
        if (props.telegramBotToken().isBlank() || props.telegramChatId().isBlank()) {
            return;
        }
        try {
            String json = mapper.writeValueAsString(
                    Map.of("chat_id", props.telegramChatId(), "text", subject + "\n" + body));
            HttpRequest req = HttpRequest.newBuilder(
                            URI.create("https://api.telegram.org/bot" + props.telegramBotToken() + "/sendMessage"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            HttpResponse<Void> res = http.send(req, HttpResponse.BodyHandlers.discarding());
            if (res.statusCode() / 100 != 2) {
                log.warn("Telegram alert was rejected with HTTP {}", res.statusCode());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // Never include the exception message: it can contain the bot token in the URL.
            log.warn("Telegram alert failed ({})", e.getClass().getSimpleName());
        }
    }

    private void sendEmail(String subject, String body) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null || props.alertEmailTo().isBlank()) {
            return;
        }
        try {
            SimpleMailMessage mail = new SimpleMailMessage();
            mail.setTo(props.alertEmailTo());
            if (!props.alertEmailFrom().isBlank()) {
                mail.setFrom(props.alertEmailFrom());
            }
            mail.setSubject(subject);
            mail.setText(body);
            sender.send(mail);
        } catch (Exception e) {
            log.warn("Email alert failed ({})", e.getClass().getSimpleName());
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}
