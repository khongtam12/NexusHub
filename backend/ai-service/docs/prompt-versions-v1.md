# Prompt Versions v1

Prompt Versions let an Owner or Admin control the agent's persona and business
communication guidance without editing code. They are stored in MongoDB
collection `prompt_versions`, scoped by tenant and bot version.

## Lifecycle

```text
Create DRAFT → edit/test → PUBLISH → active for new chat turns
                  ↑                    ↓
             rollback creates a new draft from an archived version
```

Only the newest `PUBLISHED` version is loaded into `BotVersionConfig`. Previous
published versions become `ARCHIVED` and remain immutable for audit/rollback.

## Contract

```json
{
  "persona": "Trợ lý CSKH của Acme",
  "instructions": "Xưng hô là bạn; trả lời bằng tiếng Việt, ngắn gọn và thân thiện.",
  "note": "Tone of voice Q4"
}
```

`persona` describes who the assistant is. `instructions` describes tone,
language, format and business communication preferences. It cannot override
the fixed system constraints: retrieval grounding, citations, policy checks,
verification, guardrails and handoff still take precedence.

## APIs

All mutation APIs require gateway-authenticated `X-Tenant-Id`, `X-User-Id`,
and `X-User-Role: OWNER` or `ADMIN`.

| Method | Path |
| --- | --- |
| `GET` | `/api/v1/fin-ai/prompt-versions` |
| `POST` | `/api/v1/fin-ai/prompt-versions` |
| `PUT` | `/api/v1/fin-ai/prompt-versions/{promptVersionId}` |
| `POST` | `/api/v1/fin-ai/prompt-versions/{promptVersionId}/publish` |
| `POST` | `/api/v1/fin-ai/prompt-versions/{promptVersionId}/rollback` |

## Runtime order

The generator builds its prompt in this order:

1. Fixed grounding and citation constraints.
2. Published tenant prompt guidance, explicitly marked as subordinate to the
   fixed constraints.
3. Retrieved knowledge chunks, marked as data rather than instructions.
4. Customer question.

This ordering lets the business customize communication style while preventing
its prompt text from weakening answer safety or evidence requirements.
