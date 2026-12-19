package com.codevibe.smsgateway.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "messages")
@Getter
@Setter
@NoArgsConstructor
public class SmsMessage {

    @Id
    @Column(length = 40)
    private String id;

    @Column(nullable = false)
    private Long clientId;

    @Column(nullable = false)
    private Long templateId;

    @Column(nullable = false, length = 20)
    private String destination;

    /** Rendered text, which contains the OTP. Cleared shortly after the message reaches a final state. */
    @Column(length = 1000)
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MessageStatus status;

    @Column(nullable = false)
    private int attempts;

    private Long deviceId;

    @Column(length = 100)
    private String idempotencyKey;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant lastPushAt;

    private Instant dispatchedAt;

    private Instant sentAt;

    private Instant deliveredAt;

    @Column(length = 100)
    private String failureReason;

    /** True once the final status has been delivered to the client's webhook, or no webhook applies. */
    @Column(nullable = false)
    private boolean webhookDone;

    @Column(nullable = false)
    private int webhookAttempts;

    private Instant webhookNextAt;
}
