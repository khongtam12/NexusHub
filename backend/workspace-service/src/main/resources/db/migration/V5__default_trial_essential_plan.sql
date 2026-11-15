-- Switch default trial subscriptions from ADVANCED to the lowest plan (ESSENTIAL)
-- and synchronize legacy quota columns on tenant for ESSENTIAL workspaces.
DO $$
DECLARE
    v_essential_version_id VARCHAR(36);
BEGIN
    IF to_regclass('public.tenant_subscription') IS NOT NULL
       AND to_regclass('public.plan_version') IS NOT NULL
       AND to_regclass('public.subscription_plan') IS NOT NULL THEN

        SELECT pv.id
          INTO v_essential_version_id
          FROM plan_version pv
          JOIN subscription_plan sp ON sp.id = pv.plan_id
         WHERE UPPER(sp.code) = 'ESSENTIAL'
           AND pv.status = 'PUBLISHED'
         ORDER BY pv.version_number DESC
         LIMIT 1;

        IF v_essential_version_id IS NOT NULL THEN
            UPDATE tenant_subscription ts
               SET current_plan_version_id = v_essential_version_id,
                   updated_at = CURRENT_TIMESTAMP
              FROM plan_version pv
              JOIN subscription_plan sp ON sp.id = pv.plan_id
             WHERE ts.current_plan_version_id = pv.id
               AND UPPER(sp.code) = 'ADVANCED'
               AND ts.billing_cycle IS NULL
               AND ts.status IN ('TRIAL', 'EXPIRED');

            IF to_regclass('public.tenant') IS NOT NULL THEN
                UPDATE tenant t
                   SET max_agents = 5,
                       max_channels = 3,
                       max_kb_size_mb = 100
                  FROM tenant_subscription ts
                 WHERE ts.tenant_id = t.id
                   AND ts.current_plan_version_id = v_essential_version_id;
            END IF;
        END IF;
    END IF;
END $$;

