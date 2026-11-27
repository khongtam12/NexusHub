ALTER TABLE payment_transaction
    DROP CONSTRAINT IF EXISTS payment_transaction_provider_check;

ALTER TABLE payment_transaction
    ADD CONSTRAINT payment_transaction_provider_check
    CHECK (provider IN ('MOCK', 'STRIPE', 'VNPAY', 'MOMO', 'PAYPAL', 'APIPAY'));
