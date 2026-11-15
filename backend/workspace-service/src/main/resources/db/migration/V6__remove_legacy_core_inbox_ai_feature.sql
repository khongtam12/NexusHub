DELETE FROM plan_feature_grant
WHERE feature_definition_id IN (
    SELECT id
    FROM feature_definition
    WHERE feature_key = 'CORE_INBOX_AI'
);

DELETE FROM feature_definition
WHERE feature_key = 'CORE_INBOX_AI';
