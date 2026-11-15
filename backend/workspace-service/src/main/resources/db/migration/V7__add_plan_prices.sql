-- V7: Add standard prices for ESSENTIAL, ADVANCED, and EXPERT plans

CREATE TABLE IF NOT EXISTS plan_price (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    plan_version_id VARCHAR(36) NOT NULL,
    billing_cycle VARCHAR(16) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    amount_minor BIGINT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uk_plan_price_cycle_currency UNIQUE (plan_version_id, billing_cycle, currency)
);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_plan_price_plan_version'
    ) THEN
        ALTER TABLE plan_price
            ADD CONSTRAINT fk_plan_price_plan_version
            FOREIGN KEY (plan_version_id) REFERENCES plan_version(id) ON DELETE CASCADE;
    END IF;
END $$;

DO $$
DECLARE
    v_version_id VARCHAR(36);
BEGIN
    -- 1. ESSENTIAL Plan Prices ($29/mo, $278/yr ~20% discount)
    FOR v_version_id IN
        SELECT pv.id
          FROM plan_version pv
          JOIN subscription_plan sp ON sp.id = pv.plan_id
         WHERE UPPER(sp.code) = 'ESSENTIAL'
    LOOP
        INSERT INTO plan_price (id, plan_version_id, billing_cycle, currency, amount_minor, active)
        VALUES (gen_random_uuid()::varchar, v_version_id, 'MONTHLY', 'USD', 2900, TRUE)
        ON CONFLICT (plan_version_id, billing_cycle, currency)
        DO UPDATE SET amount_minor = EXCLUDED.amount_minor, active = TRUE;

        INSERT INTO plan_price (id, plan_version_id, billing_cycle, currency, amount_minor, active)
        VALUES (gen_random_uuid()::varchar, v_version_id, 'ANNUAL', 'USD', 27800, TRUE)
        ON CONFLICT (plan_version_id, billing_cycle, currency)
        DO UPDATE SET amount_minor = EXCLUDED.amount_minor, active = TRUE;
    END LOOP;

    -- 2. ADVANCED Plan Prices ($79/mo, $758/yr ~20% discount)
    FOR v_version_id IN
        SELECT pv.id
          FROM plan_version pv
          JOIN subscription_plan sp ON sp.id = pv.plan_id
         WHERE UPPER(sp.code) = 'ADVANCED'
    LOOP
        INSERT INTO plan_price (id, plan_version_id, billing_cycle, currency, amount_minor, active)
        VALUES (gen_random_uuid()::varchar, v_version_id, 'MONTHLY', 'USD', 7900, TRUE)
        ON CONFLICT (plan_version_id, billing_cycle, currency)
        DO UPDATE SET amount_minor = EXCLUDED.amount_minor, active = TRUE;

        INSERT INTO plan_price (id, plan_version_id, billing_cycle, currency, amount_minor, active)
        VALUES (gen_random_uuid()::varchar, v_version_id, 'ANNUAL', 'USD', 75800, TRUE)
        ON CONFLICT (plan_version_id, billing_cycle, currency)
        DO UPDATE SET amount_minor = EXCLUDED.amount_minor, active = TRUE;
    END LOOP;

    -- 3. EXPERT Plan Prices ($199/mo, $1910/yr ~20% discount)
    FOR v_version_id IN
        SELECT pv.id
          FROM plan_version pv
          JOIN subscription_plan sp ON sp.id = pv.plan_id
         WHERE UPPER(sp.code) = 'EXPERT'
    LOOP
        INSERT INTO plan_price (id, plan_version_id, billing_cycle, currency, amount_minor, active)
        VALUES (gen_random_uuid()::varchar, v_version_id, 'MONTHLY', 'USD', 19900, TRUE)
        ON CONFLICT (plan_version_id, billing_cycle, currency)
        DO UPDATE SET amount_minor = EXCLUDED.amount_minor, active = TRUE;

        INSERT INTO plan_price (id, plan_version_id, billing_cycle, currency, amount_minor, active)
        VALUES (gen_random_uuid()::varchar, v_version_id, 'ANNUAL', 'USD', 191000, TRUE)
        ON CONFLICT (plan_version_id, billing_cycle, currency)
        DO UPDATE SET amount_minor = EXCLUDED.amount_minor, active = TRUE;
    END LOOP;
END $$;
