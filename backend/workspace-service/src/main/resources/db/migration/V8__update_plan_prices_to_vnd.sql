-- V8: Update standard subscription plan prices to Vietnamese Dong (VND)

DO $$
DECLARE
    v_version_id VARCHAR(36);
BEGIN
    -- Xoá cấu hình giá USD cũ đã được tạo bởi V7
    DELETE FROM plan_price WHERE currency = 'USD';

    -- 1. ESSENTIAL Plan: 499.000 ₫/tháng, 4.790.000 ₫/năm (~399.000 ₫/tháng, tiết kiệm 20%)
    FOR v_version_id IN
        SELECT pv.id
          FROM plan_version pv
          JOIN subscription_plan sp ON sp.id = pv.plan_id
         WHERE UPPER(sp.code) = 'ESSENTIAL'
    LOOP
        INSERT INTO plan_price (id, plan_version_id, billing_cycle, currency, amount_minor, active)
        VALUES (gen_random_uuid()::varchar, v_version_id, 'MONTHLY', 'VND', 499000, TRUE)
        ON CONFLICT (plan_version_id, billing_cycle, currency)
        DO UPDATE SET amount_minor = EXCLUDED.amount_minor, active = TRUE;

        INSERT INTO plan_price (id, plan_version_id, billing_cycle, currency, amount_minor, active)
        VALUES (gen_random_uuid()::varchar, v_version_id, 'ANNUAL', 'VND', 4790000, TRUE)
        ON CONFLICT (plan_version_id, billing_cycle, currency)
        DO UPDATE SET amount_minor = EXCLUDED.amount_minor, active = TRUE;
    END LOOP;

    -- 2. ADVANCED Plan: 1.290.000 ₫/tháng, 12.380.000 ₫/năm (~1.031.000 ₫/tháng, tiết kiệm 20%)
    FOR v_version_id IN
        SELECT pv.id
          FROM plan_version pv
          JOIN subscription_plan sp ON sp.id = pv.plan_id
         WHERE UPPER(sp.code) = 'ADVANCED'
    LOOP
        INSERT INTO plan_price (id, plan_version_id, billing_cycle, currency, amount_minor, active)
        VALUES (gen_random_uuid()::varchar, v_version_id, 'MONTHLY', 'VND', 1290000, TRUE)
        ON CONFLICT (plan_version_id, billing_cycle, currency)
        DO UPDATE SET amount_minor = EXCLUDED.amount_minor, active = TRUE;

        INSERT INTO plan_price (id, plan_version_id, billing_cycle, currency, amount_minor, active)
        VALUES (gen_random_uuid()::varchar, v_version_id, 'ANNUAL', 'VND', 12380000, TRUE)
        ON CONFLICT (plan_version_id, billing_cycle, currency)
        DO UPDATE SET amount_minor = EXCLUDED.amount_minor, active = TRUE;
    END LOOP;

    -- 3. EXPERT Plan: 2.990.000 ₫/tháng, 28.700.000 ₫/năm (~2.391.000 ₫/tháng, tiết kiệm 20%)
    FOR v_version_id IN
        SELECT pv.id
          FROM plan_version pv
          JOIN subscription_plan sp ON sp.id = pv.plan_id
         WHERE UPPER(sp.code) = 'EXPERT'
    LOOP
        INSERT INTO plan_price (id, plan_version_id, billing_cycle, currency, amount_minor, active)
        VALUES (gen_random_uuid()::varchar, v_version_id, 'MONTHLY', 'VND', 2990000, TRUE)
        ON CONFLICT (plan_version_id, billing_cycle, currency)
        DO UPDATE SET amount_minor = EXCLUDED.amount_minor, active = TRUE;

        INSERT INTO plan_price (id, plan_version_id, billing_cycle, currency, amount_minor, active)
        VALUES (gen_random_uuid()::varchar, v_version_id, 'ANNUAL', 'VND', 28700000, TRUE)
        ON CONFLICT (plan_version_id, billing_cycle, currency)
        DO UPDATE SET amount_minor = EXCLUDED.amount_minor, active = TRUE;
    END LOOP;
END $$;

