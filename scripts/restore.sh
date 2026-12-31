#!/usr/bin/env bash
set -euo pipefail

FILE="${1:?Usage: scripts/restore.sh backups/file.dump}"
test -f "$FILE"

# Validate the archive and checksum before touching the running service.
pg_restore --list "$FILE" >/dev/null
if [ -f "$FILE.sha256" ]; then
  (
    cd "$(dirname "$FILE")"
    sha256sum -c "$(basename "$FILE").sha256"
  )
else
  echo "Refusing restore: checksum sidecar is missing ($FILE.sha256)." >&2
  exit 1
fi

echo "WARNING: this operation replaces the current SAYER STORE database."
read -r -p "Type RESTORE to continue: " CONFIRM
[ "$CONFIRM" = "RESTORE" ] || {
  echo "Restore cancelled."
  exit 1
}

API_STOPPED=0
RESTORE_STARTED=0
RESTORE_SUCCEEDED=0

finish() {
  STATUS=$?
  trap - EXIT
  if [ "$API_STOPPED" -eq 1 ]; then
    if [ "$RESTORE_STARTED" -eq 1 ] && [ "$RESTORE_SUCCEEDED" -ne 1 ]; then
      echo "CRITICAL: database restore did not complete. API remains stopped; inspect PostgreSQL and recover using the pre-restore backup." >&2
    else
      if ! docker compose start api; then
        echo "CRITICAL: failed to restart API. Start it manually after checking database health." >&2
        [ "$STATUS" -ne 0 ] || STATUS=1
      fi
    fi
  fi
  exit "$STATUS"
}
trap finish EXIT

# Quiesce application writes and create a verified rollback point before destructive restore.
docker compose stop api
API_STOPPED=1
: "${DATABASE_PASSWORD:?DATABASE_PASSWORD is required by docker compose}"
scripts/backup.sh

RESTORE_STARTED=1
docker compose exec -T database pg_restore -U sayer_app -d sayer_store --clean --if-exists --exit-on-error < "$FILE"
RESTORE_SUCCEEDED=1

echo "Database restore completed. API will be restarted by the safety handler."
