-- Allow channel_type = 'ZALO_BOT' on databases whose tables were created by Hibernate with an enum CHECK constraint.
-- Safe to run more than once. Hibernate ddl-auto=update never rewrites an existing CHECK constraint.
BEGIN;
SET LOCAL search_path = public;
SET LOCAL lock_timeout = '5s';
DO $$
DECLARE
    item record;
BEGIN
    FOR item IN
        SELECT rel.relname AS table_name, con.conname AS constraint_name
        FROM pg_constraint con
        JOIN pg_class rel ON rel.oid = con.conrelid
        JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
        WHERE nsp.nspname = 'public'
          AND con.contype = 'c'
          AND rel.relname IN ('tenant_channels', 'channel_cleanup_tasks', 'tenant_channel_settings')
          AND pg_get_constraintdef(con.oid) ILIKE '%channel_type%'
    LOOP
        EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I', item.table_name, item.constraint_name);
    END LOOP;
END $$;
COMMIT;
