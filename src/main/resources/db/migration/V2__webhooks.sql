ALTER TABLE clients ADD COLUMN webhook_url VARCHAR(500);
ALTER TABLE clients ADD COLUMN webhook_secret VARCHAR(100);

-- Existing messages predate webhooks, so they are already "done".
ALTER TABLE messages ADD COLUMN webhook_done BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE messages ALTER COLUMN webhook_done SET DEFAULT FALSE;
ALTER TABLE messages ADD COLUMN webhook_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE messages ADD COLUMN webhook_next_at TIMESTAMPTZ;
