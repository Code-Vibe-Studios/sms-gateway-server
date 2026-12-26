CREATE TABLE clients (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    rate_limit_per_minute INT NOT NULL DEFAULT 60,
    allowed_country_codes VARCHAR(200) NOT NULL DEFAULT '+91',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE api_keys (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    client_id BIGINT NOT NULL,
    key_prefix VARCHAR(16) NOT NULL,
    key_hash VARCHAR(64) NOT NULL UNIQUE,
    last_used_at DATETIME(6),
    revoked_at DATETIME(6),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_api_keys_client_id FOREIGN KEY (client_id) REFERENCES clients (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE devices (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    fcm_token VARCHAR(500),
    secret_hash VARCHAR(64) NOT NULL,
    last_heartbeat DATETIME(6),
    battery_percent INT,
    charging BOOLEAN,
    signal_level INT,
    sim_state VARCHAR(30),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE templates (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    client_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    body VARCHAR(500) NOT NULL,
    ttl_seconds INT NOT NULL DEFAULT 120,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uq_template_client_name UNIQUE (client_id, name),
    CONSTRAINT fk_templates_client_id FOREIGN KEY (client_id) REFERENCES clients (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE messages (
    id VARCHAR(40) PRIMARY KEY,
    client_id BIGINT NOT NULL,
    template_id BIGINT NOT NULL,
    destination VARCHAR(20) NOT NULL,
    body VARCHAR(1000),
    status VARCHAR(20) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    device_id BIGINT,
    idempotency_key VARCHAR(100),
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    last_push_at DATETIME(6),
    dispatched_at DATETIME(6),
    sent_at DATETIME(6),
    delivered_at DATETIME(6),
    failure_reason VARCHAR(100),
    CONSTRAINT fk_messages_client_id FOREIGN KEY (client_id) REFERENCES clients (id),
    CONSTRAINT fk_messages_template_id FOREIGN KEY (template_id) REFERENCES templates (id),
    CONSTRAINT fk_messages_device_id FOREIGN KEY (device_id) REFERENCES devices (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_messages_status_expiry ON messages (status, expires_at);
CREATE INDEX idx_messages_client_idem ON messages (client_id, idempotency_key);
CREATE INDEX idx_messages_destination_created ON messages (destination, created_at);
CREATE INDEX idx_messages_client_created ON messages (client_id, created_at);

CREATE TABLE message_events (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    message_id VARCHAR(40) NOT NULL,
    status VARCHAR(30) NOT NULL,
    detail VARCHAR(200),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_message_events_message ON message_events (message_id);
