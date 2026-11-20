-- Local integration probe. Synthetic rows only, always rolled back on success.
BEGIN;
INSERT INTO conversations(id,tenant_id,unread_count,version) VALUES ('probe-c','probe-a',0,0);
INSERT INTO ticket_types(id,tenant_id,name,created_at,active) VALUES ('probe-type','probe-a','probe',now(),true);
INSERT INTO tickets(id,tenant_id,conversation_id,type_id,title,created_at,number,status,priority,source)
VALUES ('probe-ticket','probe-a','probe-c','probe-type','probe',now(),1,'SUBMITTED','NORMAL','AGENT');
INSERT INTO conversation_slas(conversation_id,tenant_id,attached_at,business_hours_only,removed)
VALUES ('probe-c','probe-a',now(),false,false);
INSERT INTO conversation_sla_targets(id,tenant_id,conversation_id,metric,status,target_minutes,started_at,warn_at,due_at,business_hours_only)
VALUES ('probe-target','probe-a','probe-c','FIRST_RESPONSE','ACTIVE',5,now(),now(),now(),false);
INSERT INTO team_inboxes(id,tenant_id,name,assignment_method,created_at,ignore_away_status,is_default,is_archived)
VALUES ('probe-ia','probe-a','probe','MANUAL',now(),false,false,false),('probe-ib','probe-b','probe','MANUAL',now(),false,false,false);
INSERT INTO macros(id,tenant_id,name,created_at,visibility,usage_count) VALUES ('probe-m','probe-a','probe',now(),'SHARED',0);
INSERT INTO sla_policies(id,tenant_id,name,created_at,is_default,active,business_hours_only) VALUES ('probe-p','probe-a','probe',now(),false,true,false);
INSERT INTO macro_team_inboxes(macro_id,inbox_id) VALUES ('probe-m','probe-ia');
INSERT INTO sla_policy_team_inboxes(policy_id,inbox_id) VALUES ('probe-p','probe-ia');
DO $$
BEGIN
    BEGIN
        UPDATE tickets SET tenant_id='probe-b' WHERE id='probe-ticket';
        RAISE EXCEPTION 'Expected tenant FK rejection';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    BEGIN
        UPDATE conversation_slas SET tenant_id='probe-b' WHERE conversation_id='probe-c';
        RAISE EXCEPTION 'Expected tenant FK rejection';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    BEGIN
        UPDATE conversation_sla_targets SET tenant_id='probe-b' WHERE id='probe-target';
        RAISE EXCEPTION 'Expected tenant FK rejection';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    BEGIN
        UPDATE macro_team_inboxes SET inbox_id='probe-ib' WHERE macro_id='probe-m';
        RAISE EXCEPTION 'Expected tenant FK rejection';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    BEGIN
        UPDATE sla_policy_team_inboxes SET inbox_id='probe-ib' WHERE policy_id='probe-p';
        RAISE EXCEPTION 'Expected tenant FK rejection';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
END;
$$;
ROLLBACK;
