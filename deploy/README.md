# Production preparation (single EC2, Vercel frontend)

This is an incremental starting point, not an approved production deployment.
No cloud resource, payment webhook, production DNS or live credential is created
by these files. Capacity has not been measured: the full stack may exceed an EC2
instance's memory/CPU and 60-day credit budget. Do not use a real payment or
customer data until the security, backup and recovery checks below are complete.

## Current layout

- `docker-compose.yml` defines application and infrastructure services.
- `docker-compose.prod.yml` closes infrastructure/service host ports and binds
  the API Gateway to `127.0.0.1:${GATEWAY_PORT:-8080}`. The frontend container
  is excluded by the `local-web` profile; Vercel is the intended frontend.
- `nginx/api.conf.example` is a host Nginx example, **not a ready-to-use config**.
- `.github/workflows/ci.yml` runs separate Java, Go, Python and frontend checks;
  it does not publish images or deploy. No new test suite is required for rollout.
- `.github/workflows/build-images.yml` is manually triggered on `production`.
  It checks that CI succeeded for the same commit, then builds the 13 backend
  `runtime` images for `linux/amd64` and pushes to GHCR. After all 13 builds pass,
  the optional deploy job uses GitHub OIDC and AWS SSM to update EC2.
- `compose.images.yml` replaces local builds with registry image references.

The overlay uses Compose `!override` and `!reset`: use Docker Compose 2.24.4 or
later. Existing databases and Docker volumes must not be removed during rollout.

## Configuration and validation

1. Make an inventory of existing EC2, S3, Atlas, DNS and billing resources.
   Confirm account plan, spending alerts and the exact AWS costs before creating
   any resource. Do not assume the credits cover other providers.
2. Store production secrets outside Git on the host with restricted ownership
   and file permissions, or use an approved secrets manager. Generate separate
   credentials for production. Never copy `.env` into an image or print the
   output of `docker compose config` where secrets can be captured.
3. Set `WEB_BASE_URL` to the chosen public HTTPS Vercel/custom domain and
   configure the correct public API/WSS origins, trusted proxy, cookies, CORS,
   Atlas IP access and S3 policy. Verify any setting that previously referred
   to `web:3000` when Vercel is used.
4. Validate the merged configuration **without outputting resolved secrets**:

   ```sh
   docker compose -f docker-compose.yml -f docker-compose.prod.yml config --quiet
   ```

   When testing image references, additionally set `GHCR_NAMESPACE` to the
   lowercase `ghcr.io/<owner>` and `IMAGE_TAG` to `sha-<full commit SHA>` and
   include `-f deploy/compose.images.yml`. Do not include those placeholders in
   a live rollout. `docker compose config --quiet` checks syntax, not that images
   exist, architecture matches, secrets work, or services are healthy.

5. Provision Nginx separately on the host, obtain a certificate for the chosen
   domain and adapt the example. Install a valid HTTP-only ACME configuration
   first if obtaining a new certificate; do not enable the 443 block before the
   certificate exists. Verify `nginx -t` and renewal. The example assumes
   Gateway port 8080; align it with `GATEWAY_PORT` if changed. Only inbound
   80/443 should be public. Use SSM or restrict SSH to a trusted source.
6. Review MongoDB Atlas authentication/IP allowlist; test S3 access and verify
   inbound/outbound email, WebSocket, attachment limits and proxy timeouts.

## Data and payment safety gates

- Back up every source PostgreSQL database and perform a restore test to a
  separate target before importing production data. Verify ownership, encoding,
  PostgreSQL versions and Flyway history; do not drop existing DBs or volumes.
- Keep a separate encrypted, off-host backup and test restore. Account for S3,
  snapshots, transfer and retention; verify Atlas backup separately.
- Test APIpay with sandbox credentials and a sandbox webhook first. Verify HMAC,
  duplicate delivery, amount and bank matching, delayed events and fulfillment
  recovery. A browser return URL is not payment confirmation. Use live keys and
  webhook only after explicit approval and end-to-end verification.
- Configure and verify Facebook, Telegram and email callbacks separately.
- Never regard a single EC2, restart policy or EBS snapshot as high availability.

## Production deploy via GitHub Actions and SSM

One-time setup:

1. On the production EC2 instance, confirm that SSM Agent is at least
   `3.3.2746.0` (required for SSM parameter environment variables), the stack
   already uses Compose project `support-platform`, and root Docker can pull
   the private GHCR packages. Keep the production `.env` on the server. From a
   reviewed checkout containing the new script, install it on EC2:

   ```sh
   cd /home/ubuntu/support-platform
   bash -n deploy/deploy-production.sh
   sudo install -o root -g root -m 0755 deploy/deploy-production.sh /usr/local/sbin/nexushub-deploy-production
   ```

   If you use SSM Session Manager, switch to the checkout owner's account
   before updating the checkout. Review the script and Compose files before
   allowing SSM to run them as root. Do not use this rollout for a fresh
   instance; the backing services need to be running already.
2. In Systems Manager → Documents (Singapore), update
   `NexusHubDeployProduction` with `deploy/ssm/deploy-production.json` as
   **version 2**. Keep version 1 for the existing connectivity check. If version
   2 already exists with different content, do not reuse its hash; review and
   explicitly update the workflow to pin the correct new version.
3. Get the SHA-256 hash of version 2 (shown in the SSM console when that version
   is selected, or with the AWS CLI below). In GitHub → Settings → Secrets and
   variables → Actions → Variables, create the repository variable
   `PRODUCTION_SSM_DOCUMENT_HASH` with that hash, not the Compose fingerprint.

   ```sh
   aws ssm describe-document --region ap-southeast-1 \
     --name NexusHubDeployProduction --document-version 2 \
     --query 'Document.{Hash:Hash,HashType:HashType}'
   ```

4. Keep the deploy role trust scoped to the NexusHub `production` branch.
   The workflow intentionally does not set a GitHub job environment because
   that would change the OIDC subject. Limit `ssm:SendCommand` to the custom
   document and production instance; do not grant the role access to generic
   shell documents or permission to edit SSM documents.

For each release:

1. Merge to `production` and confirm `ci.yml` succeeded for the exact commit
   to release. If necessary, run **CI** manually on that branch.
2. Select **Build production images and deploy** → **Run workflow** on
   `production`. Leave `deploy` checked to roll out, or uncheck it to publish
   images only. A failed build can leave some images published, but will not
   run the deploy job.
3. The host compares its three Compose files against the commit. If they differ,
   no containers are changed: sync the reviewed Compose configuration from
   the exact workflow commit on EC2, preserve `.env`, and retry. The workflow
   does not pull Git on EC2. It pulls all 13 images before touching containers;
   infrastructure, volumes and Vercel are not recreated by this job.
4. Confirm the SSM command succeeded and the job reports passing the loopback
   gateway health check. After the Compose rollout, the script allows up to
   180 seconds for the gateway to return HTTP 200. On failure, inspect the HTTP
   status and curl exit code in **SSM Run Command** (HTTP `000` means no HTTP
   response was received). Compose waits for configured health checks or, when
   a service has none, for the container to run. Check real traffic separately
   through the public domain (e.g. sign-in and Inbox). If the job is cancelled or
   loses contact, inspect **SSM Run Command** before retrying.

SHA tags identify the commit, but tags can still be overwritten; immutable
digests are a stronger option if needed later. There is no automatic rollback:
a failure after recreation starts can leave mixed versions, so retain the
previous deployed image tags and reviewed Compose files for manual recovery.
Only restore an older image when it is compatible with the current database
schema. Manual dispatch is an operator action, not independent approval.

Configure AWS Budgets email alerts before provisioning and monitor RAM/disk,
Docker logs and EC2 CPU credits. Alerts are delayed, not a hard spending cap.
Do not run destructive image/volume cleanup automatically without a retention
policy and verified backups.

## Production container log rotation

The production Compose overlay caps Docker's `json-file` logs at `50m` per
file and keeps at most three files per container. This does not change
application log levels or limit separate files written inside mounted volumes.

Recover disk space before starting the rollout if EC2 is already full. Sync the
Compose files from the exact release commit as usual. The deployment recreates
the backend containers as needed; it does not recreate PostgreSQL, Redis,
RabbitMQ, OpenSearch or Qdrant. Plan a separate maintenance window to recreate
those containers with their existing volumes. A plain restart does not apply
the new logging options. Keep any log history needed for investigation before
recreating containers.

Verify the running containers without printing their environment:

```sh
sudo docker inspect \
  --format '{{.Name}} {{.HostConfig.LogConfig.Type}} {{json .HostConfig.LogConfig.Config}}' \
  nexushub-contact-service nexushub-knowledge-service
```

Each recreated container should report `json-file`, `max-size=50m` and
`max-file=3` in its logging options.

## Gateway rate limits: opt-in rollout

Deploy the updated `api-gateway` image and Compose files before enabling
`GATEWAY_RATE_LIMIT_ENABLED=true`. The default is off. Nginx must overwrite
`X-Real-IP` with a verified client address (see `nginx/api.conf.example`).
Set `GATEWAY_RATE_LIMIT_TRUSTED_PROXY_IPS` to the exact last-hop IP(s) as seen
by the gateway, comma separated; Docker may present a bridge address rather
than loopback. Leave it blank for direct local access. Do not trust forwarded
headers globally, a whole subnet, or a peer shared with untrusted callers.
Keep the production gateway port reachable only by the trusted front end.

Each budget is configured as `refill tokens per second,capacity,cost per request`:

| Setting | Default | Scope | Initial burst |
| --- | --- | --- | --- |
| `GATEWAY_RATE_LIMIT_AUTH` | `1,30,3` | Client IP; login, registration, Google sign-in, OTP verification and password reset | 10 |
| `GATEWAY_RATE_LIMIT_OTP` | `1,5,5` | Client IP; forgot password and resend OTP share the bucket | 1 |
| `GATEWAY_RATE_LIMIT_AI_PREVIEW` | `1,8,1` | Verified workspace + user; Test Replies and integration/tool tests | 8 |
| `GATEWAY_RATE_LIMIT_AI_JOBS` | `1,30,30` | Verified workspace; Golden Suite run, Knowledge resync and gap detection share the bucket | 1 |

Only the listed POST operations are limited. Rejection by quota is HTTP 429
with `Retry-After` in seconds; unavailable rate-limit checks return HTTP 503
for those operations. Read requests, CORS preflight, webhooks, Widget and
WebSocket do not use this filter. This is throttling, not a job lock or an
account-level anti-abuse limit. Monitor the `gateway.rate.limit.requests`
metric by `policy` and `decision` without exporting client identities.

Verify on a staging workspace through the actual proxy: normal sign-in
still works, a repeated test request at the quota boundary returns 429,
then works again after the stated delay. Check that read requests still work
while a POST is limited, and that clients behind the same proxy but on
different public IPs do not share the Auth bucket. If rollout needs reverting,
set `GATEWAY_RATE_LIMIT_ENABLED=false` and recreate only `api-gateway` with the
same deployed image and Compose files; a plain restart does not reload env.

## Web Widget write limits

Deploy `channel-service`, `api-gateway` (to expose `Retry-After` to Widget
origins), and the updated Web Widget script before setting
`WIDGET_WRITE_RATE_LIMIT_ENABLED=true` in the deployment env. The flag
defaults to off; after changing it, recreate `channel-service`.

The default is 12 message requests per 30 seconds and 12 file uploads per
60 seconds, in separate Redis windows per channel and verified guest.
The upload budget allows one full 10-file message. Reads, preflight,
session issuance, socket tickets and WebSocket traffic are unchanged.
HTTP 429 includes `Retry-After`; the Widget keeps the draft for manual
retry. If the limiter cannot check Redis, these two writes return 503.
This is a per-visitor quota, not an IP-wide limit or a multipart body-size limit.

## Private Messenger images: staging check

- Keep both upload flags off in production until the staging check passes.
  Set `CHAT_PRIVATE_ATTACHMENTS_ENABLED=true` in message-service only for the
  staging rollout, and build the staging frontend with
  `NEXT_PUBLIC_CHAT_PRIVATE_ATTACHMENTS_ENABLED=true`. Set a distinct real
  `CHAT_ATTACHMENT_UPLOAD_SECRET` and configure the same real
  `STORAGE_INTERNAL_TOKEN` in storage-service, message-service and channel-service.
- On the staging bucket, allow the staging frontend origin for PUT with the
  headers returned in `requiredHeaders`, including `Content-Type` and
  `If-None-Match`. Keep the object private.
- Send a PNG from Inbox as agent A. Check that the browser PUT succeeds, the
  message is created with a private key and no stored file URL, and the actual
  image arrives on Messenger. If Meta cannot fetch it, keep the feature off.
- Reassign the conversation to agent B, open the history as B and verify the
  image loads. A member without conversation visibility must not receive new
  links. Links already issued can remain usable for their five-minute lifetime.
- Turning off the backend upload flag blocks new grants but leaves reads
  available for older private attachments while the internal token is set.

### Instagram private attachments

- The separate Instagram flags were removed (plan D3). The Messenger flags
  above now cover every chat channel: Messenger, Instagram, Telegram, Zalo Bot,
  and internal notes. channel-service also reads
  `CHAT_PRIVATE_ATTACHMENTS_ENABLED`: with it on, inbound media is stored as a
  private key only, so deploy the frontend that requests signed links first.
- Deploy message-service before channel-service so the internal private-part
  route is available.
- Keep `channel.inbound.outbox.instagram.enabled` enabled (its default)
  so new Instagram webhook replies go through the quote resolver.
- In a test Instagram DM, send two PNG/JPEG images with a short text. Check
  that each arrives once, no permanent S3 URL is stored, and replying to each
  image in Instagram quotes the same Inbox message. Check that a reassigned
  teammate can open the images and a member outside the conversation cannot
  obtain new links.

### Fin AI handoff auto-assignment

- Update conversation-service and ai-service together. They use the private
  `/internal/fin/initial-routing` and `/internal/fin/conversations/{id}/handoff`
  routes; neither is a public gateway endpoint. Compose configures the AI
  service address for Conversation Service automatically.
- New inbound conversations on a Live channel start with Fin and do not run
  inbox assignment until Fin actually hands off. Off and Shadow channels, or
  an unavailable Fin routing lookup, keep the normal human assignment path.
- The default `FIN_HANDOFF_AUTO_ASSIGN_ENABLED=false` preserves manual
  queue assignment. New Fin handoffs stay on the human path even with the
  flag off. Existing conversations are not backfilled or auto-assigned.
- Set `FIN_HANDOFF_AUTO_ASSIGN_ENABLED=true` for conversation-service to
  enable auto-assignment across all workspaces, subject to each inbox's policy
  and agent availability. Recreate the service to apply environment changes.
- On a test Live channel, verify Balanced and Round Robin with available
  agents, then verify that manual inboxes, after-hours handoffs and handoffs
  without an eligible agent stay in their queue. An agent's manual takeover
  must not be overwritten. Search conversation-service logs for
  `ai_handoff_assignment` and the reported outcome.
- Roll back automatic dispatch by turning the flag off. Pending conversations
  can still be assigned manually; the human ownership protection stays on.
