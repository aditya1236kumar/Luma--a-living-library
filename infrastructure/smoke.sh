#!/usr/bin/env bash
# Runs only against the isolated, disposable Compose database created by CI.
set -euo pipefail
: "${CI:?This check stops the CI database}"

java -jar backend/target/luma-api-0.1.0.jar > backend/target/smoke.log 2>&1 &
api=$!
(cd frontend && exec node node_modules/vite/bin/vite.js --host 127.0.0.1) &
web=$!
trap 'kill "$web" "$api" 2>/dev/null || true' EXIT

wait_for_status() {
  local expected_http="$1" expected_status="$2" actual
  for _ in {1..45}; do
    if ! kill -0 "$api" || ! kill -0 "$web"; then
      break
    fi
    actual=$(curl --silent --max-time 8 -o backend/target/health.json -w '%{http_code}' \
      http://127.0.0.1:5173/api/v1/health) || actual=000
    if [[ "$actual" == "$expected_http" ]] && jq -e --arg value "$expected_status" \
      '.status == $value' backend/target/health.json >/dev/null; then
      return 0
    fi
    sleep 2
  done
  echo "Expected HTTP $expected_http and $expected_status" >&2
  tail -n 25 backend/target/smoke.log >&2
  return 1
}

wait_for_status 200 UP
docker compose stop db
wait_for_status 503 DOWN
docker compose up -d --wait db
wait_for_status 200 UP
