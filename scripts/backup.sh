#!/usr/bin/env bash
set -euo pipefail
: "${DATABASE_PASSWORD:?DATABASE_PASSWORD is required by docker compose}"

BACKUP_DIR="${BACKUP_DIR:-./backups}"
mkdir -p "$BACKUP_DIR"
umask 077

STAMP="$(date -u +%Y%m%dT%H%M%SZ)"
FILE="$BACKUP_DIR/sayer-store-$STAMP-$$.dump"
TMP_FILE="$(mktemp "$BACKUP_DIR/.sayer-store-backup.XXXXXX")"
TMP_CHECKSUM="$TMP_FILE.sha256"

cleanup() {
  rm -f -- "$TMP_FILE" "$TMP_CHECKSUM"
}
trap cleanup EXIT

# Write to a private temporary file so an interrupted dump is never presented as a backup.
docker compose exec -T database pg_dump -U sayer_app -d sayer_store -Fc > "$TMP_FILE"

# Validate that PostgreSQL can read the archive before publishing it.
test -s "$TMP_FILE"
pg_restore --list "$TMP_FILE" >/dev/null

mv -- "$TMP_FILE" "$FILE"
sha256sum "$FILE" > "$TMP_CHECKSUM"
mv -- "$TMP_CHECKSUM" "$FILE.sha256"

echo "Verified backup created: $FILE"
