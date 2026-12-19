package com.codevibe.smsgateway.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One row per state change, kept for audit. Never holds the OTP text. */
@Entity
@Table(name = "message_events")
@Getter
@Setter
@NoArgsConstructor
public class MessageEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40)
    private String messageId;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(length = 200)
    private String detail;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    public static MessageEvent of(String messageId, String status, String detail) {
        MessageEvent e = new MessageEvent();
        e.messageId = messageId;
        e.status = status;
        e.detail = detail;
        return e;
    }
}
