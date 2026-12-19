package com.codevibe.smsgateway.api;

import com.codevibe.smsgateway.domain.DeviceResult;
import com.codevibe.smsgateway.domain.MessageStatus;
import com.codevibe.smsgateway.domain.SmsMessage;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Request and response shapes. JSON is snake_case (see spring.jackson.property-naming-strategy). */
public final class Dto {

    private Dto() {
    }

    // ---- client (TMT) ----

    public record SendRequest(
            @NotBlank String to,
            @NotBlank String template,
            Map<String, String> variables,
            @Size(max = 100) String idempotencyKey) {
    }

    public record SendResponse(String id, MessageStatus status, Instant expiresAt) {
    }

    public record MessageView(
            String id,
            MessageStatus status,
            int attempts,
            String failureReason,
            Instant createdAt,
            Instant expiresAt,
            Instant sentAt,
            Instant deliveredAt) {

        public static MessageView of(SmsMessage m) {
            return new MessageView(m.getId(), m.getStatus(), m.getAttempts(), m.getFailureReason(),
                    m.getCreatedAt(), m.getExpiresAt(), m.getSentAt(), m.getDeliveredAt());
        }
    }

    // ---- device (Android phone) ----

    public record RegisterRequest(@NotBlank @Size(max = 500) String fcmToken) {
    }

    public record HeartbeatRequest(
            @Min(0) @Max(100) Integer batteryPercent,
            Boolean charging,
            Integer signalLevel,
            @Size(max = 30) String simState) {
    }

    public record HeartbeatResponse(List<String> pendingMessageIds) {
    }

    public record JobView(String id, String to, String text, Instant expiresAt) {
    }

    public record ResultRequest(@NotNull DeviceResult status, @Size(max = 100) String reason) {
    }

    public record StatusResponse(String id, MessageStatus status) {
    }

    // ---- admin ----

    public record CreateClientRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 200) String allowedCountryCodes,
            @Min(1) Integer rateLimitPerMinute) {
    }

    public record ClientView(Long id, String name, String status, int rateLimitPerMinute, String allowedCountryCodes,
                             String webhookUrl) {
    }

    /** url null or blank removes the webhook. The secret is returned once, when a webhook is set. */
    public record SetWebhookRequest(@Size(max = 500) String url) {
    }

    public record WebhookView(String url, String secret) {
    }

    public record ApiKeyView(Long id, String prefix, Instant createdAt, Instant lastUsedAt, Instant revokedAt) {
    }

    public record UpdateTemplateRequest(
            @Size(max = 100) String name,
            @Size(max = 500) String body,
            @Min(10) @Max(900) Integer ttlSeconds) {
    }

    public record KeyView(Long id, String prefix, String apiKey) {
    }

    public record CreateTemplateRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 500) String body,
            @Min(10) @Max(900) Integer ttlSeconds) {
    }

    public record TemplateView(Long id, String name, String body, int ttlSeconds) {
    }

    public record CreateDeviceRequest(@NotBlank @Size(max = 100) String name) {
    }

    public record DeviceCreated(Long id, String name, String secret) {
    }

    public record DeviceView(
            Long id,
            String name,
            boolean online,
            Instant lastHeartbeat,
            Integer batteryPercent,
            Boolean charging,
            String simState) {
    }

    public record AdminMessageView(
            String id,
            Long clientId,
            String toMasked,
            MessageStatus status,
            int attempts,
            String failureReason,
            Instant createdAt) {
    }

    public record QueueView(long depth, List<AdminMessageView> messages) {
    }

    public record HealthView(String status, boolean deviceOnline, Instant lastDeviceHeartbeat, long queueDepth) {
    }
}
