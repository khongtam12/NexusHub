UPDATE knowledge_contents
SET visibility = 'PUBLIC'
WHERE source = 'AGENT_ANSWER_PROMOTED'
  AND type = 'PUBLIC_ARTICLE'
  AND visibility = 'INTERNAL';
