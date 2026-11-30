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
  it does not publish images or deploy. CI must pass before deployment is added.
- `.github/workflows/build-images.yml` is manually triggered on `production`.
  It checks that CI succeeded for the same commit, then builds the 13 backend
  `runtime` images for `linux/amd64` and pushes to GHCR. This operator action
  publishes packages and can consume GitHub Actions and registry quotas; it does
  not deploy to EC2. Enable package permissions before trying it.
- `compose.images.yml` replaces local builds with registry image references.
  It is a preparation overlay, not a deployment or rollback script.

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

## Deployment still to implement and verify

The manual image build must finish successfully for **every** service before a
release is considered. A failed matrix can leave only some images published.
Tags identify the commit but GHCR tags can be overwritten; record and deploy
immutable image digests before production. Configure private package access for
EC2 using least-privilege credentials and a credential rotation procedure.

Implement an explicitly triggered deploy using least-privilege access, a saved
digest manifest and health checks. Manual dispatch is an operator action, not
an independent reviewer approval. GitHub plan/repository restrictions on required
reviewers must be checked. Rollback of images is not rollback of Flyway schema;
use backward-compatible migrations and a separate database recovery plan.

Configure AWS Budgets email alerts before provisioning and monitor RAM/disk,
Docker logs and EC2 CPU credits. Alerts are delayed, not a hard spending cap.
Do not run destructive image/volume cleanup automatically without a retention
policy and verified backups.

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

### Instagram private image pilot

- Deploy message-service before channel-service so the internal private-part
  route is available. Deploy conversation-service and the frontend before
  enabling Instagram. Keep both new flags off until ready for a pilot.
- In addition to the Messenger flags above, set
  `CHAT_PRIVATE_INSTAGRAM_ATTACHMENTS_ENABLED=true` for conversation-service
  and build the frontend with
  `NEXT_PUBLIC_CHAT_PRIVATE_INSTAGRAM_ATTACHMENTS_ENABLED=true`.
  Telegram and Zalo keep their existing attachment behavior.
- Keep `channel.inbound.outbox.instagram.enabled` enabled (its default)
  so new Instagram webhook replies go through the quote resolver.
- In a test Instagram DM, send two PNG/JPEG images with a short text. Check
  that each arrives once, no permanent S3 URL is stored, and replying to each
  image in Instagram quotes the same Inbox message. Check that a reassigned
  teammate can open the images and a member outside the conversation cannot
  obtain new links.
