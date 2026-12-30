#!/usr/bin/env bash
set -euo pipefail
: "${DATABASE_PASSWORD:?DATABASE_PASSWORD is required}"
BACKUP_DIR="${BACKUP_DIR:-./backups}"
mkdir -p "$BACKUP_DIR"
STAMP="$(date -u +%Y%m%dT%H%M%SZ)"
FILE="$BACKUP_DIR/sayer-store-$STAMP.dump"
docker compose exec -T database pg_dump -U sayer_app -d sayer_store -Fc > "$FILE"
sha256sum "$FILE" > "$FILE.sha256"
echo "Backup created: $FILE"
