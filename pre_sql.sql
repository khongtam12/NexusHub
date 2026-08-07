INSERT INTO
    tenant_custom_role (
        id,
        tenant_id,
        name,
        description,
        is_system,
        deleted,
        permissions
    )
VALUES (
        'SYS_OWNER',
        NULL,
        'Owner',
        'Has full access to all workspace settings, billing, teammates, and conversation data.',
        true,
        false,
        '{"settings":{"access":"ALL"},"inbox":{"access":"ALL"},"reports":{"access":"ALL"},"knowledge":{"access":"ALL"},"data_security":{"access":"ALL"}}'
    ),
    (
        'SYS_ADMIN',
        NULL,
        'Admin',
        'Can manage teammates, channels, and settings, but cannot delete the workspace.',
        true,
        false,
        '{"settings":{"access":"ALL"},"inbox":{"access":"ALL"},"reports":{"access":"ALL"},"knowledge":{"access":"ALL"}}'
    ),
    (
        'SYS_AGENT',
        NULL,
        'Agent / Teammate',
        'Can view and reply to assigned inbox conversations and use AI Copilot features.',
        true,
        false,
        '{"inbox":{"access":"ALL"},"knowledge":{"access":"ALL"}}'
    ) ON CONFLICT (id) DO NOTHING;