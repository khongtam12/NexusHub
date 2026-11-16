ALTER TABLE payment_transaction
    ADD COLUMN IF NOT EXISTS qr_url VARCHAR(1000),
    ADD COLUMN IF NOT EXISTS payment_content VARCHAR(160),
    ADD COLUMN IF NOT EXISTS bank_public_id VARCHAR(160),
    ADD COLUMN IF NOT EXISTS provider_sandbox BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS payment_webhook_event (
    id VARCHAR(36) PRIMARY KEY,
    provider VARCHAR(24) NOT NULL,
    provider_event_id VARCHAR(160) NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    payment_transaction_id VARCHAR(36) REFERENCES payment_transaction(id),
    sandbox BOOLEAN NOT NULL DEFAULT FALSE,
    live_test BOOLEAN NOT NULL DEFAULT FALSE,
    raw_payload TEXT NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    status VARCHAR(24) NOT NULL,
    error_message VARCHAR(1000),
    received_at TIMESTAMP NOT NULL,
    processed_at TIMESTAMP,
    CONSTRAINT uk_payment_webhook_provider_event UNIQUE (provider, provider_event_id)
);

CREATE INDEX IF NOT EXISTS idx_payment_webhook_received
    ON payment_webhook_event (received_at);

-- Keep at most one checkout that can still receive or apply a payment for each
-- tenant. PROCESSING wins over PENDING_PAYMENT because money has already arrived.
WITH ranked_open_orders AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY tenant_id
               ORDER BY CASE WHEN status = 'PROCESSING' THEN 0 ELSE 1 END,
                        created_at DESC
           ) AS position
    FROM billing_order
    WHERE status IN ('PENDING_PAYMENT', 'PROCESSING')
), duplicate_open_orders AS (
    SELECT id FROM ranked_open_orders WHERE position > 1
)
UPDATE payment_transaction
SET status = 'CANCELED', updated_at = CURRENT_TIMESTAMP
WHERE billing_order_id IN (SELECT id FROM duplicate_open_orders)
  AND status IN ('CREATED', 'PENDING');

WITH ranked_open_orders AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY tenant_id
               ORDER BY CASE WHEN status = 'PROCESSING' THEN 0 ELSE 1 END,
                        created_at DESC
           ) AS position
    FROM billing_order
    WHERE status IN ('PENDING_PAYMENT', 'PROCESSING')
)
UPDATE billing_order
SET status = 'CANCELED', canceled_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP,
    fulfillment_error = 'Closed automatically while enforcing one open checkout per workspace'
WHERE id IN (SELECT id FROM ranked_open_orders WHERE position > 1);

CREATE UNIQUE INDEX IF NOT EXISTS uk_billing_order_one_open_per_tenant
    ON billing_order (tenant_id)
    WHERE status IN ('PENDING_PAYMENT', 'PROCESSING');
