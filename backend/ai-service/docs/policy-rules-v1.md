# Deterministic tenant policy rules (v1)

`policy_rules` is a versioned configuration belonging to a Fin AI Agent bot
version. It is checked twice in the answer pipeline and does not call an LLM:

1. `PRE`: after routing but before cache lookup/retrieval. It can stop a
   sensitive request before any answer is reused or generated.
2. `POST`: after a grounded draft is produced but before it is assembled and
   delivered. It is a final deterministic safety net.

## Rule contract

```json
{
  "code": "legal-advice-handoff",
  "stage": "PRE",
  "action": "FORCE_HANDOFF",
  "phrases": ["tư vấn pháp lý", "legal advice"],
  "priority": 100,
  "enabled": true
}
```

| Field | Meaning |
| --- | --- |
| `code` | Stable, tenant-unique ID used by trace/audit data. |
| `stage` | `PRE` or `POST`. |
| `action` | `BLOCK`, `FORCE_HANDOFF`, or `REDACT`. Any non-`ALLOW` action currently follows the safe handoff path. |
| `phrases` | Non-empty literal phrases. Matching ignores case, Unicode representation, and repeated whitespace. |
| `priority` | Optional integer; higher values win. Equal values retain the declared rule order. |
| `enabled` | Optional; defaults to `true`. |

No regular expressions or arbitrary scripts are accepted. This keeps policy
evaluation deterministic, easy to explain in Test Lab, and prevents a tenant
configuration from causing regex denial-of-service.

## Runtime flow

`info_task_processor._process_info_task` calls `policy.check_pre` before the
Verified Answer Cache and calls `policy.check_post` before citations and media
attachments are assembled. A matched non-allow rule routes the task to the
existing escalation ladder. The trace stores the stage and the matched rule
code, allowing the future Admin Test Lab to show why the answer was blocked.

## Deliberate scope of v1

Phase 5A supplied the deterministic enforcement engine. Phase 5B adds policy
version persistence and APIs; prompt versions and Test Lab editing remain the
next phases. The current demo configuration remains empty, so runtime behaviour
does not change until a tenant explicitly publishes a rule.

## Policy Version lifecycle (Phase 5B)

Policy configurations are persisted in MongoDB collection `policy_versions`,
scoped by `tenant_id` and the active `bot_version_id`.

```text
create draft → edit draft → publish → runtime uses it
                       ↘ archived version → rollback creates a new draft
```

Publishing archives the previous published version; it never overwrites its
rules. The runtime loads only the newest `PUBLISHED` policy. If config storage
is temporarily unavailable, it falls back to the safe empty demo policy rather
than interrupting customer chat.

The API is under `/api/v1/fin-ai/policy-versions`:

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/` | List a tenant's versions. |
| `POST` | `/` | Create a draft. |
| `PUT` | `/{policyVersionId}` | Replace rules in a draft. |
| `POST` | `/{policyVersionId}/publish` | Publish a draft. |
| `POST` | `/{policyVersionId}/rollback` | Copy an old version into a new draft. |

Mutation requests require gateway-provided `X-Tenant-Id`, `X-User-Id`, and an
`X-User-Role` of `OWNER` or `ADMIN`. The API stores creator/updater/publisher
metadata for audit. A future Admin UI must test a draft before allowing publish.
