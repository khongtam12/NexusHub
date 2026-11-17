-- V1 was a Flyway baseline for installations whose schema had previously been
-- created by Hibernate. Flyway runs before Hibernate, though, so a brand-new
-- database needs these tables before the historical V2+ migrations execute.
--
-- Keep every statement additive and idempotent: installations already baselined
-- at V1 simply keep their Hibernate-managed tables and continue with V2+.

CREATE TABLE IF NOT EXISTS tenant (
    id VARCHAR(36) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    customer_facing_name VARCHAR(255),
    timezone VARCHAR(255) DEFAULT 'Asia/Ho_Chi_Minh',
    slug VARCHAR(255) NOT NULL UNIQUE,
    app_id VARCHAR(20) UNIQUE,
    status VARCHAR(255) NOT NULL,
    active_mode VARCHAR(255) NOT NULL,
    max_agents INTEGER NOT NULL,
    max_channels INTEGER NOT NULL,
    max_kb_size_mb INTEGER NOT NULL,
    company_size_band VARCHAR(64),
    expected_agents INTEGER,
    enable_companies BOOLEAN DEFAULT TRUE,
    prevent_company_updates BOOLEAN DEFAULT FALSE,
    enable_test_workspace BOOLEAN DEFAULT FALSE,
    show_attribution BOOLEAN DEFAULT TRUE,
    disable_team_mentions BOOLEAN DEFAULT FALSE,
    hide_csat_scores BOOLEAN DEFAULT FALSE,
    deleted BOOLEAN DEFAULT FALSE,
    deleted_at TIMESTAMP,
    show_teammate_presence BOOLEAN DEFAULT TRUE,
    auto_away_enabled BOOLEAN DEFAULT TRUE,
    auto_away_inactivity_minutes INTEGER DEFAULT 15,
    created_at TIMESTAMP,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS tenant_domain (
    id VARCHAR(36) PRIMARY KEY,
    domain VARCHAR(255) NOT NULL UNIQUE,
    is_custom BOOLEAN NOT NULL,
    is_verified BOOLEAN NOT NULL,
    tenant_id VARCHAR(36) NOT NULL REFERENCES tenant(id)
);

CREATE TABLE IF NOT EXISTS brands (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(36) NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    logo_url VARCHAR(500),
    is_default BOOLEAN NOT NULL,
    archived_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_brand_tenant_name UNIQUE (tenant_id, name)
);

CREATE TABLE IF NOT EXISTS subscription_plan (
    id VARCHAR(36) PRIMARY KEY,
    code VARCHAR(64) NOT NULL,
    name VARCHAR(255) NOT NULL,
    description VARCHAR(1000),
    tier_rank INTEGER NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uk_subscription_plan_code UNIQUE (code)
);

CREATE TABLE IF NOT EXISTS plan_version (
    id VARCHAR(36) PRIMARY KEY,
    plan_id VARCHAR(36) NOT NULL REFERENCES subscription_plan(id),
    version_number INTEGER NOT NULL,
    status VARCHAR(32) NOT NULL,
    effective_from TIMESTAMP,
    effective_to TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_plan_version_number UNIQUE (plan_id, version_number)
);

CREATE TABLE IF NOT EXISTS feature_definition (
    id VARCHAR(36) PRIMARY KEY,
    feature_key VARCHAR(100) NOT NULL,
    display_name VARCHAR(255) NOT NULL,
    description VARCHAR(1000),
    owning_service VARCHAR(100) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uk_feature_definition_key UNIQUE (feature_key)
);

CREATE TABLE IF NOT EXISTS quota_definition (
    id VARCHAR(36) PRIMARY KEY,
    quota_key VARCHAR(100) NOT NULL,
    display_name VARCHAR(255) NOT NULL,
    unit VARCHAR(32) NOT NULL,
    owning_service VARCHAR(100) NOT NULL,
    CONSTRAINT uk_quota_definition_key UNIQUE (quota_key)
);

CREATE TABLE IF NOT EXISTS plan_feature_grant (
    id VARCHAR(36) PRIMARY KEY,
    plan_version_id VARCHAR(36) NOT NULL REFERENCES plan_version(id),
    feature_definition_id VARCHAR(36) NOT NULL REFERENCES feature_definition(id),
    enabled BOOLEAN NOT NULL,
    CONSTRAINT uk_plan_feature_grant UNIQUE (plan_version_id, feature_definition_id)
);

CREATE TABLE IF NOT EXISTS plan_quota_limit (
    id VARCHAR(36) PRIMARY KEY,
    plan_version_id VARCHAR(36) NOT NULL REFERENCES plan_version(id),
    quota_definition_id VARCHAR(36) NOT NULL REFERENCES quota_definition(id),
    limit_value BIGINT,
    unlimited BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_plan_quota_limit UNIQUE (plan_version_id, quota_definition_id)
);

CREATE TABLE IF NOT EXISTS tenant_subscription (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(36) NOT NULL REFERENCES tenant(id),
    current_plan_version_id VARCHAR(36) NOT NULL REFERENCES plan_version(id),
    scheduled_plan_version_id VARCHAR(36) REFERENCES plan_version(id),
    status VARCHAR(32) NOT NULL,
    billing_cycle VARCHAR(16),
    trial_ends_at TIMESTAMP,
    trial_started_at TIMESTAMP,
    trial_consumed_at TIMESTAMP,
    current_period_start TIMESTAMP,
    current_period_end TIMESTAMP,
    cancel_at_period_end BOOLEAN NOT NULL DEFAULT FALSE,
    provider VARCHAR(64),
    provider_customer_id VARCHAR(255),
    provider_subscription_id VARCHAR(255),
    entity_version BIGINT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_tenant_subscription_tenant UNIQUE (tenant_id)
);

CREATE TABLE IF NOT EXISTS subscription_change (
    id VARCHAR(36) PRIMARY KEY,
    tenant_subscription_id VARCHAR(36) NOT NULL REFERENCES tenant_subscription(id),
    target_plan_version_id VARCHAR(36) NOT NULL REFERENCES plan_version(id),
    target_billing_cycle VARCHAR(16) NOT NULL,
    change_type VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    effective_at TIMESTAMP NOT NULL,
    requested_by VARCHAR(64) NOT NULL,
    requested_at TIMESTAMP NOT NULL,
    canceled_at TIMESTAMP,
    failure_reason VARCHAR(1000),
    entity_version BIGINT
);

CREATE INDEX IF NOT EXISTS idx_subscription_change_due
    ON subscription_change (status, effective_at);
CREATE INDEX IF NOT EXISTS idx_subscription_change_subscription
    ON subscription_change (tenant_subscription_id, requested_at);

CREATE TABLE IF NOT EXISTS plan_price (
    id VARCHAR(36) PRIMARY KEY,
    plan_version_id VARCHAR(36) NOT NULL,
    billing_cycle VARCHAR(16) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    amount_minor BIGINT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uk_plan_price_cycle_currency UNIQUE (plan_version_id, billing_cycle, currency),
    CONSTRAINT fk_plan_price_plan_version
        FOREIGN KEY (plan_version_id) REFERENCES plan_version(id) ON DELETE CASCADE
);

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
    canceled_at TIMESTAMP,
    fulfilled_at TIMESTAMP,
    fulfillment_error VARCHAR(1000),
    public_error_code VARCHAR(64),
    internal_diagnostic TEXT,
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
    qr_url VARCHAR(1000),
    payment_content VARCHAR(160),
    bank_public_id VARCHAR(160),
    provider_sandbox BOOLEAN NOT NULL DEFAULT FALSE,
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
