ALTER TABLE IF EXISTS tenant_subscription
    ADD COLUMN IF NOT EXISTS trial_started_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS trial_consumed_at TIMESTAMP;

UPDATE tenant_subscription
SET trial_started_at = COALESCE(trial_started_at, created_at)
WHERE trial_ends_at IS NOT NULL;

UPDATE tenant_subscription
SET trial_consumed_at = COALESCE(trial_consumed_at, trial_ends_at, updated_at, CURRENT_TIMESTAMP)
WHERE trial_ends_at IS NOT NULL
  AND (status <> 'TRIAL' OR trial_ends_at <= CURRENT_TIMESTAMP);
