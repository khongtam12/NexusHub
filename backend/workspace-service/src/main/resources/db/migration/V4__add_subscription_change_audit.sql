-- Existing installations already have the Hibernate baseline tables. On a
-- completely empty database Hibernate creates all entities after Flyway, so
-- this migration intentionally becomes a no-op there.
DO $$
BEGIN
    IF to_regclass('public.tenant_subscription') IS NOT NULL
       AND to_regclass('public.plan_version') IS NOT NULL THEN
        CREATE TABLE IF NOT EXISTS subscription_change (
            id VARCHAR(36) PRIMARY KEY,
            tenant_subscription_id VARCHAR(36) NOT NULL,
            target_plan_version_id VARCHAR(36) NOT NULL,
            target_billing_cycle VARCHAR(16) NOT NULL,
            change_type VARCHAR(32) NOT NULL,
            status VARCHAR(32) NOT NULL,
            effective_at TIMESTAMP NOT NULL,
            requested_by VARCHAR(64) NOT NULL,
            requested_at TIMESTAMP NOT NULL,
            canceled_at TIMESTAMP,
            failure_reason VARCHAR(1000),
            entity_version BIGINT,
            CONSTRAINT fk_subscription_change_subscription
                FOREIGN KEY (tenant_subscription_id) REFERENCES tenant_subscription(id),
            CONSTRAINT fk_subscription_change_plan_version
                FOREIGN KEY (target_plan_version_id) REFERENCES plan_version(id)
        );

        CREATE INDEX IF NOT EXISTS idx_subscription_change_due
            ON subscription_change(status, effective_at);
        CREATE INDEX IF NOT EXISTS idx_subscription_change_subscription
            ON subscription_change(tenant_subscription_id, requested_at);
    END IF;
END $$;
