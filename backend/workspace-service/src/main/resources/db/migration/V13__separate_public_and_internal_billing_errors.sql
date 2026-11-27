ALTER TABLE billing_order
    ADD COLUMN IF NOT EXISTS public_error_code VARCHAR(64),
    ADD COLUMN IF NOT EXISTS internal_diagnostic TEXT;

COMMENT ON COLUMN billing_order.fulfillment_error IS
    'User-safe fulfillment message only. Never store exception messages or stack traces here.';
COMMENT ON COLUMN billing_order.public_error_code IS
    'Stable public error code suitable for API and UI mapping.';
COMMENT ON COLUMN billing_order.internal_diagnostic IS
    'Internal diagnostic for operators. Must never be returned by public APIs.';
