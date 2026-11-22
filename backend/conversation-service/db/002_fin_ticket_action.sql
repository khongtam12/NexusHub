-- Apply to conversation-service before enabling Fin WRITE. No tenant is opted in by default.
-- Safe to run idempotently on fresh, Hibernate-bootstrapped, or already-migrated databases.
BEGIN;
SET LOCAL search_path = public;
SET LOCAL lock_timeout = '5s';
ALTER TABLE tickets DROP CONSTRAINT IF EXISTS tickets_source_check;
ALTER TABLE tickets ADD CONSTRAINT tickets_source_check CHECK (source IN ('AGENT','EMAIL_AUTO','FIN_AI'));
CREATE TABLE IF NOT EXISTS fin_ticket_defaults (
    tenant_id varchar PRIMARY KEY,
    type_id varchar NOT NULL
);
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_fin_ticket_defaults_tenant_type'
    ) THEN
        ALTER TABLE fin_ticket_defaults
            ADD CONSTRAINT fk_fin_ticket_defaults_tenant_type
            FOREIGN KEY (tenant_id, type_id) REFERENCES ticket_types(tenant_id, id);
    END IF;
END $$;
-- Retain the receipt even if staff subsequently delete the ticket.
CREATE TABLE IF NOT EXISTS fin_action_receipts (
    tenant_id varchar NOT NULL,
    action_id uuid NOT NULL,
    action_type varchar NOT NULL,
    request_hash varchar(64) NOT NULL,
    response_json jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, action_id)
);
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_fin_action_receipts_response_object'
    ) THEN
        ALTER TABLE fin_action_receipts
            ADD CONSTRAINT chk_fin_action_receipts_response_object
            CHECK (jsonb_typeof(response_json) = 'object');
    END IF;
END $$;
COMMIT;
