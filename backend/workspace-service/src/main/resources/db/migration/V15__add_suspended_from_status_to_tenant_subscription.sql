ALTER TABLE tenant_subscription
    ADD COLUMN IF NOT EXISTS suspended_from_status VARCHAR(32);

