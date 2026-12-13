ALTER TABLE plan_price
    ADD COLUMN IF NOT EXISTS discount_percent NUMERIC(5,2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS tax_percent NUMERIC(5,2) NOT NULL DEFAULT 0;

ALTER TABLE plan_price
    DROP CONSTRAINT IF EXISTS chk_plan_price_discount_percent,
    ADD CONSTRAINT chk_plan_price_discount_percent CHECK (discount_percent >= 0 AND discount_percent <= 99.99);

ALTER TABLE plan_price
    DROP CONSTRAINT IF EXISTS chk_plan_price_tax_percent,
    ADD CONSTRAINT chk_plan_price_tax_percent CHECK (tax_percent >= 0 AND tax_percent <= 100);

