package com.codevibe.smsgateway.service;

import com.codevibe.smsgateway.api.ApiException;
import com.codevibe.smsgateway.api.Dto;
import com.codevibe.smsgateway.config.GatewayProperties;
import com.codevibe.smsgateway.domain.Client;
import com.codevibe.smsgateway.domain.MessageEvent;
import com.codevibe.smsgateway.domain.MessageStatus;
import com.codevibe.smsgateway.domain.MessageTemplate;
import com.codevibe.smsgateway.domain.SmsMessage;
import com.codevibe.smsgateway.repo.DeviceRepository;
import com.codevibe.smsgateway.repo.MessageEventRepository;
import com.codevibe.smsgateway.repo.MessageRepository;
import com.codevibe.smsgateway.repo.TemplateRepository;
import com.codevibe.smsgateway.util.Hashing;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MessageService {

    private static final Pattern E164 = Pattern.compile("^\\+[1-9]\\d{7,14}$");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*(\\w+)\\s*}}");
    private static final int IDEMPOTENCY_WINDOW_MINUTES = 10;

    private final MessageRepository messages;
    private final MessageEventRepository events;
    private final TemplateRepository templates;
    private final DeviceRepository devices;
    private final GatewayProperties props;
    private final ApplicationEventPublisher publisher;

    @Transactional
    public SmsMessage create(Client client, Dto.SendRequest req) {
        Instant now = Instant.now();

        if (req.idempotencyKey() != null && !req.idempotencyKey().isBlank()) {
            Optional<SmsMessage> existing = messages.findByClientIdAndIdempotencyKeyAndCreatedAtAfter(
                    client.getId(), req.idempotencyKey(), now.minus(IDEMPOTENCY_WINDOW_MINUTES, ChronoUnit.MINUTES));
            if (existing.isPresent()) {
                return existing.get();
            }
        }

        String to = req.to().trim();
        if (!E164.matcher(to).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NUMBER", "Number must be in E.164 format, e.g. +919876543210");
        }
        boolean allowed = Arrays.stream(client.getAllowedCountryCodes().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .anyMatch(to::startsWith);
        if (!allowed) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NUMBER_NOT_ALLOWED", "Country code is not allowed for this client");
        }

        MessageTemplate template = templates.findByClientIdAndName(client.getId(), req.template())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TEMPLATE", "Unknown template"));
        String text = render(template.getBody(), req.variables());

        if (messages.countByClientIdAndCreatedAtAfter(client.getId(), now.minusSeconds(60)) >= client.getRateLimitPerMinute()
                || messages.countByDestinationAndCreatedAtAfter(to, now.minus(props.numberLimitWindowMinutes(), ChronoUnit.MINUTES))
                        >= props.numberLimit()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many messages, slow down");
        }

        if (devices.findFirstByLastHeartbeatAfterOrderByLastHeartbeatDesc(now.minusSeconds(props.deviceOfflineSeconds())).isEmpty()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DEVICE_OFFLINE", "No sending phone is online");
        }

        SmsMessage m = new SmsMessage();
        m.setId("msg_" + Hashing.randomHex(10));
        m.setClientId(client.getId());
        m.setTemplateId(template.getId());
        m.setDestination(to);
        m.setBody(text);
        m.setStatus(MessageStatus.QUEUED);
        m.setIdempotencyKey(blankToNull(req.idempotencyKey()));
        m.setCreatedAt(now);
        m.setExpiresAt(now.plusSeconds(template.getTtlSeconds() > 0 ? template.getTtlSeconds() : props.defaultTtlSeconds()));
        messages.save(m);
        events.save(MessageEvent.of(m.getId(), "QUEUED", null));
        publisher.publishEvent(new MessageQueuedEvent(m.getId()));
        return m;
    }

    @Transactional(readOnly = true)
    public SmsMessage getForClient(Client client, String id) {
        return messages.findById(id)
                .filter(m -> m.getClientId().equals(client.getId()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MESSAGE_NOT_FOUND", "No such message"));
    }

    static String render(String template, Map<String, String> variables) {
        Map<String, String> vars = variables == null ? Map.of() : variables;
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String value = vars.get(matcher.group(1));
            if (value == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TEMPLATE",
                        "Missing variable: " + matcher.group(1));
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
