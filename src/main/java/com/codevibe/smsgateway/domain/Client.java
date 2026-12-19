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

@Entity
@Table(name = "clients")
@Getter
@Setter
@NoArgsConstructor
public class Client {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 20)
    private String status = "ACTIVE";

    @Column(nullable = false)
    private int rateLimitPerMinute = 60;

    /** Comma-separated prefixes such as "+91,+971". */
    @Column(nullable = false, length = 200)
    private String allowedCountryCodes = "+91";

    /** Where final message statuses are posted; null when the client has no webhook. */
    @Column(length = 500)
    private String webhookUrl;

    /** Signs webhook bodies (HMAC-SHA256). Shown to the admin once, when the webhook is set. */
    @Column(length = 100)
    private String webhookSecret;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();
}
