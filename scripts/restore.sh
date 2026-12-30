#!/usr/bin/env bash
set -euo pipefail
FILE="${1:?Usage: scripts/restore.sh backups/file.dump}"
test -f "$FILE"
[ ! -f "$FILE.sha256" ] || sha256sum -c "$FILE.sha256"
echo "WARNING: restores replace current database contents."
read -r -p "Type RESTORE to continue: " CONFIRM
[ "$CONFIRM" = "RESTORE" ]
docker compose stop api
docker compose exec -T database pg_restore -U sayer_app -d sayer_store --clean --if-exists < "$FILE"
docker compose start api
