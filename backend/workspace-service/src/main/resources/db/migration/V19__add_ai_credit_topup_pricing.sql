-- PR 5 (Mức 2): Dynamic platform pricing table for AI Credit Top-up.
-- Allows SUPER_ADMIN to update unit price and purchase bounds without restarting workspace-service.

CREATE TABLE IF NOT EXISTS ai_credit_topup_pricing (
    id VARCHAR(36) PRIMARY KEY,
    unit_price_per_1k_vnd BIGINT NOT NULL,
    min_credits BIGINT NOT NULL,
    max_credits BIGINT NOT NULL,
    step_credits BIGINT NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'VND',
    updated_by_user_id VARCHAR(100) NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT chk_topup_pricing_unit_price_positive CHECK (unit_price_per_1k_vnd > 0),
    CONSTRAINT chk_topup_pricing_min_positive CHECK (min_credits > 0),
    CONSTRAINT chk_topup_pricing_max_ge_min CHECK (max_credits >= min_credits),
    CONSTRAINT chk_topup_pricing_step_positive CHECK (step_credits > 0)
);

INSERT INTO ai_credit_topup_pricing (
    id,
    unit_price_per_1k_vnd,
    min_credits,
    max_credits,
    step_credits,
    currency,
    updated_by_user_id,
    updated_at
)
VALUES (
    'DEFAULT',
    50000,
    1000,
    500000,
    1000,
    'VND',
    'system',
    CURRENT_TIMESTAMP AT TIME ZONE 'UTC'
)
ON CONFLICT (id) DO NOTHING;

