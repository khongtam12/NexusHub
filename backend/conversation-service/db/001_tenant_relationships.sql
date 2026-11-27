-- Apply once, after the conversation-service tables exist. psql -v ON_ERROR_STOP=1
BEGIN;
SET LOCAL search_path = public;
SET LOCAL lock_timeout = '5s';
ALTER TABLE conversations ADD CONSTRAINT uq_conversations_tenant_key UNIQUE (tenant_id, id);
ALTER TABLE ticket_types ADD CONSTRAINT uq_ticket_types_tenant_key UNIQUE (tenant_id, id);
ALTER TABLE conversation_slas ADD CONSTRAINT uq_conversation_slas_tenant_key UNIQUE (tenant_id, conversation_id);
ALTER TABLE macros ADD CONSTRAINT uq_macros_tenant_key UNIQUE (tenant_id, id);
ALTER TABLE sla_policies ADD CONSTRAINT uq_sla_policies_tenant_key UNIQUE (tenant_id, id);
ALTER TABLE team_inboxes ADD CONSTRAINT uq_team_inboxes_tenant_key UNIQUE (tenant_id, id);
ALTER TABLE tickets ADD CONSTRAINT fk_tickets_conversation_id_tenant FOREIGN KEY (tenant_id, conversation_id) REFERENCES conversations (tenant_id, id);
ALTER TABLE tickets ADD CONSTRAINT fk_tickets_type_id_tenant FOREIGN KEY (tenant_id, type_id) REFERENCES ticket_types (tenant_id, id);
ALTER TABLE conversation_slas ADD CONSTRAINT fk_conversation_slas_conversation_id_tenant FOREIGN KEY (tenant_id, conversation_id) REFERENCES conversations (tenant_id, id);
ALTER TABLE conversation_sla_targets ADD CONSTRAINT fk_conversation_sla_targets_conversation_id_tenant FOREIGN KEY (tenant_id, conversation_id) REFERENCES conversation_slas (tenant_id, conversation_id);

-- Hibernate writes the two association IDs. Derive the tenant from the owner;
-- both composite FKs then enforce the same tenant, including on parent updates.
ALTER TABLE macro_team_inboxes ADD COLUMN tenant_id varchar(255);
UPDATE macro_team_inboxes l SET tenant_id = p.tenant_id FROM macros p WHERE p.id = l.macro_id;
ALTER TABLE macro_team_inboxes ALTER COLUMN tenant_id SET NOT NULL;
CREATE FUNCTION set_macro_team_inboxes_tenant() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    SELECT p.tenant_id INTO STRICT NEW.tenant_id FROM public.macros p WHERE p.id = NEW.macro_id;
    RETURN NEW;
END;
$$;
CREATE TRIGGER fill_tenant BEFORE INSERT OR UPDATE ON macro_team_inboxes
FOR EACH ROW EXECUTE FUNCTION set_macro_team_inboxes_tenant();
ALTER TABLE macro_team_inboxes ADD CONSTRAINT fk_macro_team_inboxes_owner_tenant FOREIGN KEY (tenant_id, macro_id) REFERENCES macros(tenant_id,id);
ALTER TABLE macro_team_inboxes ADD CONSTRAINT fk_macro_team_inboxes_inbox_tenant FOREIGN KEY (tenant_id, inbox_id) REFERENCES team_inboxes(tenant_id,id);

-- Hibernate writes the two association IDs. Derive the tenant from the owner;
-- both composite FKs then enforce the same tenant, including on parent updates.
ALTER TABLE sla_policy_team_inboxes ADD COLUMN tenant_id varchar(255);
UPDATE sla_policy_team_inboxes l SET tenant_id = p.tenant_id FROM sla_policies p WHERE p.id = l.policy_id;
ALTER TABLE sla_policy_team_inboxes ALTER COLUMN tenant_id SET NOT NULL;
CREATE FUNCTION set_sla_policy_team_inboxes_tenant() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    SELECT p.tenant_id INTO STRICT NEW.tenant_id FROM public.sla_policies p WHERE p.id = NEW.policy_id;
    RETURN NEW;
END;
$$;
CREATE TRIGGER fill_tenant BEFORE INSERT OR UPDATE ON sla_policy_team_inboxes
FOR EACH ROW EXECUTE FUNCTION set_sla_policy_team_inboxes_tenant();
ALTER TABLE sla_policy_team_inboxes ADD CONSTRAINT fk_sla_policy_team_inboxes_owner_tenant FOREIGN KEY (tenant_id, policy_id) REFERENCES sla_policies(tenant_id,id);
ALTER TABLE sla_policy_team_inboxes ADD CONSTRAINT fk_sla_policy_team_inboxes_inbox_tenant FOREIGN KEY (tenant_id, inbox_id) REFERENCES team_inboxes(tenant_id,id);
COMMIT;
