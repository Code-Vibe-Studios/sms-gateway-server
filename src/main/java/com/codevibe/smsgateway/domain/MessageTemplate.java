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
@Table(name = "templates")
@Getter
@Setter
@NoArgsConstructor
public class MessageTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long clientId;

    @Column(nullable = false, length = 100)
    private String name;

    /** Text with {{variable}} placeholders. */
    @Column(nullable = false, length = 500)
    private String body;

    @Column(nullable = false)
    private int ttlSeconds = 120;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();
}
