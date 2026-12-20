-- PR 5 (v4): Self-service AI Credit Top-up tables (3-table streamlined design).
-- Top-up grants expire at subscription currentPeriodEnd (same lifecycle as workspace period).

CREATE TABLE IF NOT EXISTS ai_credit_topup_order (
    id VARCHAR(36) PRIMARY KEY,
    order_number VARCHAR(64) NOT NULL,
    tenant_id VARCHAR(36) NOT NULL,
    credits_amount BIGINT NOT NULL,
    unit_price_per_1k_vnd_snapshot BIGINT NOT NULL,
    amount_vnd BIGINT NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'VND',
    billing_period_start TIMESTAMP NOT NULL,
    grant_expires_at_snapshot TIMESTAMP NOT NULL,
    status VARCHAR(32) NOT NULL,
    payment_provider VARCHAR(32) NOT NULL,
    provider_payment_ref VARCHAR(160) NULL,
    qr_url VARCHAR(1000) NULL,
    payment_content VARCHAR(160) NULL,
    bank_public_id VARCHAR(160) NULL,
    provider_sandbox BOOLEAN NOT NULL DEFAULT FALSE,
    payment_expires_at TIMESTAMP NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    requested_by_user_id VARCHAR(64) NOT NULL,
    paid_at TIMESTAMP NULL,
    canceled_at TIMESTAMP NULL,
    review_reason VARCHAR(500) NULL,
    entity_version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_topup_order_number UNIQUE (order_number),
    CONSTRAINT uk_topup_order_id_tenant UNIQUE (id, tenant_id),
    CONSTRAINT uk_topup_order_tenant_idempotency UNIQUE (tenant_id, idempotency_key),
    CONSTRAINT chk_topup_order_credits_positive CHECK (credits_amount > 0),
    CONSTRAINT chk_topup_order_amount_positive CHECK (amount_vnd > 0)
);

CREATE INDEX IF NOT EXISTS idx_topup_order_tenant_created ON ai_credit_topup_order (tenant_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_topup_order_status_expires ON ai_credit_topup_order (status, payment_expires_at);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_topup_order_tenant'
    ) THEN
        ALTER TABLE ai_credit_topup_order
            ADD CONSTRAINT fk_topup_order_tenant
            FOREIGN KEY (tenant_id) REFERENCES tenant (id) ON DELETE RESTRICT;

END IF;

END $$;

CREATE TABLE IF NOT EXISTS ai_credit_topup_payment_transaction (
    id VARCHAR(36) PRIMARY KEY,
    topup_order_id VARCHAR(36) NOT NULL,
    tenant_id VARCHAR(36) NOT NULL,
    provider VARCHAR(32) NOT NULL,
    provider_transaction_id VARCHAR(160) NULL,
    provider_event_id VARCHAR(160) NULL,
    amount_vnd BIGINT NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'VND',
    status VARCHAR(32) NOT NULL,
    raw_payload TEXT NULL,
    received_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_topup_payment_tx_order ON ai_credit_topup_payment_transaction (
    topup_order_id,
    received_at DESC
);

CREATE INDEX IF NOT EXISTS idx_topup_payment_tx_provider_tx ON ai_credit_topup_payment_transaction (
    provider,
    provider_transaction_id
);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_topup_payment_tx_order'
    ) THEN
        ALTER TABLE ai_credit_topup_payment_transaction
            ADD CONSTRAINT fk_topup_payment_tx_order
            FOREIGN KEY (topup_order_id) REFERENCES ai_credit_topup_order (id) ON DELETE RESTRICT;

END IF;

END $$;

CREATE TABLE IF NOT EXISTS tenant_ai_credit_topup_grant (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(36) NOT NULL,
    topup_order_id VARCHAR(36) NOT NULL,
    billing_period_start TIMESTAMP NOT NULL,
    granted_micro_credits BIGINT NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_topup_grant_order UNIQUE (topup_order_id),
    CONSTRAINT chk_topup_grant_micro_positive CHECK (granted_micro_credits > 0)
);

CREATE INDEX IF NOT EXISTS idx_topup_grant_tenant_period_expires ON tenant_ai_credit_topup_grant (
    tenant_id,
    billing_period_start,
    status,
    expires_at
);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_topup_grant_tenant'
    ) THEN
        ALTER TABLE tenant_ai_credit_topup_grant
            ADD CONSTRAINT fk_topup_grant_tenant
            FOREIGN KEY (tenant_id) REFERENCES tenant (id) ON DELETE RESTRICT;

END IF;

IF NOT EXISTS (
    SELECT 1
    FROM pg_constraint
    WHERE
        conname = 'fk_topup_grant_order_tenant'
) THEN
ALTER TABLE tenant_ai_credit_topup_grant
ADD CONSTRAINT fk_topup_grant_order_tenant FOREIGN KEY (topup_order_id, tenant_id) REFERENCES ai_credit_topup_order (id, tenant_id) ON DELETE RESTRICT;

END IF;

END $$;