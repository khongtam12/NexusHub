#!/usr/bin/env bash
set -euo pipefail
umask 077

if [[ $# != 2 || ! $1 =~ ^[0-9a-f]{40}$ || ! $2 =~ ^[0-9a-f]{64}$ ]]; then
  echo "Expected a full commit SHA and a Compose fingerprint." >&2
  exit 2
fi
if (( EUID != 0 )); then
  echo "Run this script as root via the approved SSM document." >&2
  exit 2
fi

export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
export GHCR_NAMESPACE=ghcr.io/khongtam12 IMAGE_TAG="sha-$1"
expected_hash=$2

exec 9>/run/lock/nexushub-production-deploy.lock
flock -n 9 || { echo "Another production rollout is running." >&2; exit 1; }
cd /home/ubuntu/support-platform
if [[ ! -f .env ]]; then
  echo "Missing the existing production .env." >&2
  exit 1
fi
compose_files=(docker-compose.yml docker-compose.prod.yml deploy/compose.images.yml)
actual_hash=$(sha256sum "${compose_files[@]}" | sha256sum | cut -d ' ' -f 1)
if [[ "$actual_hash" != "$expected_hash" ]]; then
  echo "Production Compose files differ from the verified commit. No containers were changed." >&2
  exit 1
fi

compose() {
  docker compose --project-name support-platform --env-file .env \
    -f "${compose_files[0]}" -f "${compose_files[1]}" -f "${compose_files[2]}" "$@"
}

foundation=(workspace-service membership-service identity-service storage-service contact-service taxonomy-service conversation-service message-service)
workers=(notification-service channel-service knowledge-service ai-service)
compose config --quiet
compose pull --quiet "${foundation[@]}" "${workers[@]}" api-gateway

rollout() {
  compose up -d --no-deps --no-build --pull never --wait --wait-timeout 180 "$@"
}

rollout "${foundation[@]}"
rollout "${workers[@]}"
rollout api-gateway

gateway_bind=$(compose port api-gateway 8080)
if [[ ! "$gateway_bind" =~ ^127\.0\.0\.1:([0-9]+)$ ]]; then
  echo "Unexpected gateway host binding." >&2
  exit 1
fi
gateway_port=${BASH_REMATCH[1]}
for ((attempt=0; attempt<24; attempt++)); do
  if status=$(curl --noproxy '*' --silent --output /dev/null --write-out '%{http_code}' \
    --max-time 3 "http://127.0.0.1:${gateway_port}/actuator/health") && [[ "$status" == 200 ]]; then
    echo "NEXUSHUB_DEPLOY_OK"
    exit 0
  fi
  sleep 3
done
echo "Gateway health check failed after deployment." >&2
exit 1
