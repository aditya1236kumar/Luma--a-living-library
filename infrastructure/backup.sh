#!/usr/bin/env bash
# The host receives only the public encryption recipient.
set -euo pipefail
umask 077
: "${AGE_RECIPIENT:`Missing public age recipient}" "${BACKUP_REMOTE:`Missing rclone destination}"
cd "$(dirname "$0")/.."
stack=(docker compose --env-file "${LUMA_ENV:-/etc/luma/production.env}" -f compose.production.yml)
archive="luma-$(date -u +%Y%m%dT%H%M%SZ).dump.age"
work=$(mktemp -d)
trap 'rm -f "$work/$archive"; rmdir "$work"' EXIT
"${stack[@]}" exec -T db pg_dump -U luma_app -Fc -d luma | age -r "$AGE_RECIPIENT" -o "$work/$archive"
test -s "$work/$archive"
rclone copyto --immutable "$work/$archive" "${BACKUP_REMOTE%/}/$archive"
rclone check --one-way --download "$work" "$BACKUP_REMOTE"
printf 'Uploaded and checked %s\n' "$archive"
