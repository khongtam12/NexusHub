ALTER TABLE billing_order
    ADD COLUMN IF NOT EXISTS canceled_at TIMESTAMP;
