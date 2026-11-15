DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'tenant'
          AND column_name = 'expected_full_members'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'tenant'
          AND column_name = 'expected_agents'
    ) THEN
        ALTER TABLE tenant RENAME COLUMN expected_full_members TO expected_agents;
    ELSIF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'tenant'
          AND column_name = 'expected_full_members'
    ) AND EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'tenant'
          AND column_name = 'expected_agents'
    ) THEN
        UPDATE tenant
        SET expected_agents = COALESCE(expected_agents, expected_full_members);
        ALTER TABLE tenant DROP COLUMN expected_full_members;
    END IF;
END $$;
