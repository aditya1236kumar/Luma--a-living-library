#!/usr/bin/env bash
# Sourced on first boot by the PostgreSQL image. Never print the credential.
(
  set -euo pipefail
  export APP_PASSWORD
  APP_PASSWORD=$(cat /run/secrets/DB_PASSWORD)
  test -n "$APP_PASSWORD"
  psql --username postgres --dbname luma -v ON_ERROR_STOP=1 <<'SQL'
\getenv app_password APP_PASSWORD
CREATE ROLE luma_app LOGIN PASSWORD :'app_password';
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT USAGE, CREATE ON SCHEMA public TO luma_app;
CREATE EXTENSION IF NOT EXISTS vector;
SQL
)
