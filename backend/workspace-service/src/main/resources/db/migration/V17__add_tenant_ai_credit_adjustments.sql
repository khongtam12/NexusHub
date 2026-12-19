-- Phase 3: Persist Super Admin additive AI credit adjustments with DB-level FK integrity.

CREATE TABLE IF NOT EXISTS tenant_ai_credit_adjustments (
    id VARCHAR(36) PRIMARY KEY,
    tenant_id VARCHAR(36) NOT NULL,
    credits_delta BIGINT NOT NULL,
    reason VARCHAR(500) NOT NULL,
    expires_at TIMESTAMP NULL,
    billing_period_start TIMESTAMP NULL,
    actor_user_id VARCHAR(100) NOT NULL,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_ai_credit_adj_tenant_expires
    ON tenant_ai_credit_adjustments (tenant_id, expires_at);

CREATE INDEX IF NOT EXISTS idx_ai_credit_adj_tenant_period
    ON tenant_ai_credit_adjustments (tenant_id, billing_period_start, expires_at);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'fk_ai_credit_adj_tenant'
    ) THEN
        ALTER TABLE tenant_ai_credit_adjustments
            ADD CONSTRAINT fk_ai_credit_adj_tenant
            FOREIGN KEY (tenant_id) REFERENCES tenant (id) ON DELETE RESTRICT;
    END IF;
END $$;

