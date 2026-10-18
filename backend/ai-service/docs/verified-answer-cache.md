# Verified-answer cache

The cache is an opt-in exact-match Redis cache. Enable it only after shadow or
test-tenant review:

```dotenv
VERIFIED_ANSWER_CACHE_ENABLED=true
VERIFIED_ANSWER_CACHE_TTL_SECONDS=86400
```

An answer is written only when the full generation has passed verification and
is not partial. Lookup occurs after the pre-policy check. Keys contain the
tenant ID, bot version ID, a tenant knowledge epoch, and a SHA-256 hash of the
normalized query; raw customer questions are not present in Redis key names.

Every successful knowledge publish, unpublish, archive, or deletion advances
the tenant epoch. Existing entries are then unreachable immediately, without
using an expensive Redis key scan. Redis failures are cache misses and never
block a customer response or knowledge publication.
