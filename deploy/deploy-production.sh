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

wait_for_gateway_health() {
  local url=$1 budget=$2
  local started=$SECONDS deadline=$((SECONDS + budget))
  local attempt=0 remaining probe_timeout pause http_status=000 curl_exit=0

  while (( SECONDS < deadline )); do
    remaining=$((deadline - SECONDS))
    (( remaining > 0 )) || break
    probe_timeout=$((remaining < 5 ? remaining : 5))
    attempt=$((attempt + 1))
    curl_exit=0
    http_status=$(curl --noproxy '*' --silent --output /dev/null --write-out '%{http_code}' \
      --max-time "$probe_timeout" "$url") || curl_exit=$?

    if (( curl_exit == 0 )) && [[ "$http_status" == 200 ]]; then
      printf 'Gateway health check passed after %ss (%s attempts).\n' "$((SECONDS - started))" "$attempt"
      return 0
    fi

    # Keep SSM output bounded and avoid logging the Actuator response body.
    if (( attempt == 1 || attempt % 5 == 0 )); then
      printf 'Gateway not ready after %ss (attempt %s, HTTP %s, curl exit %s).\n' \
        "$((SECONDS - started))" "$attempt" "${http_status:-000}" "$curl_exit" >&2
    fi

    remaining=$((deadline - SECONDS))
    (( remaining > 0 )) || break
    pause=$((remaining < 3 ? remaining : 3))
    sleep "$pause"
  done

  printf 'Gateway health check failed after %ss (%s attempts; last HTTP %s, curl exit %s). Containers were already started; no automatic rollback was performed.\n' \
    "$((SECONDS - started))" "$attempt" "${http_status:-000}" "$curl_exit" >&2
  return 1
}

wait_for_gateway_health "http://${gateway_bind}/actuator/health" 180
echo "NEXUSHUB_DEPLOY_OK"
