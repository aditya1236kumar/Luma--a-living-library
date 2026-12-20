#!/usr/bin/env bash
# Isolated CI deployment. No public DNS, external providers or production credentials.
set -euo pipefail
: "${GITHUB_RUN_ID:?Use a disposable CI runner}"
export RELEASE="ci-$GITHUB_RUN_ID-${GITHUB_RUN_ATTEMPT:-1}"
export LUMA_DOMAIN=localhost BIND_ADDRESS=127.0.0.1
export SECRETS_DIR
SECRETS_DIR=$(mktemp -d)
export MAIL_FROM=test@example.invalid SMTP_HOST=localhost SMTP_USERNAME=fixture
export DOCUMENT_BUCKET=luma-test DOCUMENT_REGION=us-east-1 AI_ENABLED=false
stack=(docker compose -p "luma-$RELEASE" --env-file infrastructure/production.env.example -f compose.production.yml)
cleanup() {
  "${stack[@]}" down -v --remove-orphans
  rm -f "$SECRETS_DIR"/{db_admin,DB_PASSWORD,credentials.properties,aws,root.crt}
  rmdir "$SECRETS_DIR"
}
trap cleanup EXIT
printf '%s' "$(openssl rand -hex 32)" > "$SECRETS_DIR/db_admin"
printf '%s' "$(openssl rand -hex 32)" > "$SECRETS_DIR/DB_PASSWORD"
printf 'SMTP_PASSWORD=%s\n' "$(openssl rand -hex 32)" > "$SECRETS_DIR/credentials.properties"
touch "$SECRETS_DIR/aws"
chmod 444 "$SECRETS_DIR"/*
docker compose --profile app config -q
"${stack[@]}" config -q
"${stack[@]}" build
"${stack[@]}" up --no-build --wait --wait-timeout 240
for service in api web db; do
  test "$("${stack[@]}" exec -T "$service" id -u)" -ne 0
done
# Trust only this run's private CA.
"${stack[@]}" cp web:/data/caddy/pki/authorities/local/root.crt "$SECRETS_DIR/root.crt"
edge() { curl -4 --cacert "$SECRETS_DIR/root.crt" -fsS --max-time 12 "https://localhost$1"; }
edge /api/v1/health | jq -e '.status=="UP"'
edge /library | grep 'id="root"'
test "$(curl -4 -s -o /dev/null -w '%{http_code}' http://localhost/library)" = 308
test "$(curl -4 --cacert "$SECRETS_DIR/root.crt" -s -o /dev/null -w '%{http_code}' https://localhost/actuator/metrics)" = 404
curl -4 -fsS --cacert "$SECRETS_DIR/root.crt" -D - -o /dev/null https://localhost/api/v1/auth/csrf |
  grep -i '^set-cookie: __Host-LUMA_SESSION=' | grep -iq 'secure'
db() { "${stack[@]}" exec -T db "$@"; }
sql() { db psql -X -U postgres -d "$1" -v ON_ERROR_STOP=1 -Atc "$2"; }
test "$(sql luma "SELECT count(*) FROM flyway_schema_history WHERE success AND version='13'")" = 1
test "$(sql luma "SELECT rolsuper FROM pg_roles WHERE rolname='luma_app'")" = f
db createdb -U postgres -O luma_app recovered
sql recovered 'CREATE EXTENSION vector'
db pg_dump -U luma_app -Fc -d luma | db pg_restore --exit-on-error --single-transaction --no-owner --no-acl --no-comments -U luma_app -d recovered
test "$(sql recovered "SELECT count(*) FROM flyway_schema_history WHERE success AND version='13'")" = 1
test "$(sql recovered "SELECT vector_dims('[1,2]'::vector)")" = 2
"${stack[@]}" restart api
"${stack[@]}" up --no-build --wait --wait-timeout 240
edge /api/v1/health | jq -e '.status=="UP"'
