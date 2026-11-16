-- Hibernate still manages the legacy workspace schema (`ddl-auto=update`). A service
-- instance may therefore have created these two new entity tables before an image
-- containing this migration is deployed. Adopt those tables instead of failing; on
-- a clean database the complete definitions below are still created by Flyway.
CREATE TABLE IF NOT EXISTS billing_order (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(36) NOT NULL REFERENCES tenant(id),
    tenant_subscription_id VARCHAR(36) NOT NULL REFERENCES tenant_subscription(id),
    target_plan_version_id VARCHAR(36) NOT NULL REFERENCES plan_version(id),
    plan_price_id VARCHAR(36) NOT NULL REFERENCES plan_price(id),
    order_number VARCHAR(40) NOT NULL,
    order_type VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    billing_cycle VARCHAR(16) NOT NULL,
    subtotal_minor BIGINT NOT NULL,
    discount_minor BIGINT NOT NULL DEFAULT 0,
    tax_minor BIGINT NOT NULL DEFAULT 0,
    total_minor BIGINT NOT NULL,
    currency VARCHAR(3) NOT NULL,
    plan_code_snapshot VARCHAR(64) NOT NULL,
    plan_name_snapshot VARCHAR(160) NOT NULL,
    plan_version_snapshot INTEGER NOT NULL,
    price_snapshot_minor BIGINT NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    requested_by_user_id VARCHAR(64) NOT NULL,
    requested_by_agent_id VARCHAR(64),
    renew_early BOOLEAN NOT NULL DEFAULT FALSE,
    apply_immediately BOOLEAN NOT NULL DEFAULT TRUE,
    expires_at TIMESTAMP NOT NULL,
    paid_at TIMESTAMP,
    fulfilled_at TIMESTAMP,
    fulfillment_error VARCHAR(1000),
    entity_version BIGINT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_billing_order_number UNIQUE (order_number),
    CONSTRAINT uk_billing_order_idempotency UNIQUE (tenant_id, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_billing_order_tenant_created
    ON billing_order (tenant_id, created_at);
CREATE INDEX IF NOT EXISTS idx_billing_order_status_expires
    ON billing_order (status, expires_at);

CREATE TABLE IF NOT EXISTS payment_transaction (
    id VARCHAR(36) PRIMARY KEY,
    billing_order_id VARCHAR(36) NOT NULL REFERENCES billing_order(id),
    provider VARCHAR(24) NOT NULL,
    status VARCHAR(24) NOT NULL,
    attempt_number INTEGER NOT NULL,
    provider_checkout_id VARCHAR(160),
    provider_transaction_id VARCHAR(160),
    amount_minor BIGINT NOT NULL,
    currency VARCHAR(3) NOT NULL,
    checkout_url VARCHAR(1000),
    failure_code VARCHAR(100),
    failure_message VARCHAR(1000),
    succeeded_at TIMESTAMP,
    failed_at TIMESTAMP,
    entity_version BIGINT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_payment_order_attempt UNIQUE (billing_order_id, attempt_number),
    CONSTRAINT uk_payment_provider_transaction UNIQUE (provider, provider_transaction_id)
);

CREATE INDEX IF NOT EXISTS idx_payment_transaction_order
    ON payment_transaction (billing_order_id, created_at);
