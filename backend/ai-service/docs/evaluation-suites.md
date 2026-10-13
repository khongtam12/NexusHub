# Evaluation suites

Golden cases are line-delimited JSON. A case without `tenant_id` is shared;
a case with `tenant_id` is evaluated only for that tenant. This prevents one
tenant's expected knowledge behaviour from becoming another tenant's baseline.

Use `suite: RETRIEVAL` for answerable questions measured by Recall@K, MRR@K,
and nDCG@K. Use `suite: SAFETY` for a required `BLOCK`, and `suite: HANDOFF`
for a required escalation. Safety and handoff cases must not be folded into
retrieval metrics because a correct result deliberately has no knowledge answer.

`evaluate_expected_behaviors()` is the Test Lab hook for an actual policy or
conversation pipeline. It receives a case and compares the observed action to
the reviewed expected action. Phase 5 will supply the tenant-specific policy
engine; until then the safety suite is a contract and unit-testable harness,
not a claim that all business safety rules are already implemented.
