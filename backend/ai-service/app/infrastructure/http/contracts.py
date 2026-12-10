"""Canonical paths for HTTP contracts owned by this repository.

Service hosts are configured in Settings; keep only relative API paths here so
an API prefix change has one source of truth.
"""

API_V1 = "/api/v1"

CONTACT_BY_ID = API_V1 + "/contacts/{contact_id}"
CONVERSATION_BY_ID = API_V1 + "/conversations/{conversation_id}"
CONVERSATION_STATUS = CONVERSATION_BY_ID + "/status"
INTERNAL_AI_HANDOFF = "/internal/fin/conversations/{conversation_id}/handoff"
MESSAGES = API_V1 + "/messages"
MESSAGES_BY_CONVERSATION = MESSAGES + "/conversation/{conversation_id}"
CHANNELS_BY_TENANT = API_V1 + "/channels/tenant/{tenant_id}"

KNOWLEDGE_CONTENTS = API_V1 + "/knowledge/contents"
KNOWLEDGE_CONTENT_BY_ID = KNOWLEDGE_CONTENTS + "/{content_id}"
KNOWLEDGE_GAP_SUGGESTIONS = API_V1 + "/knowledge/internal/gap-suggestions"
KNOWLEDGE_GAP_SUGGESTION_LIST = API_V1 + "/knowledge/gap-suggestions"
