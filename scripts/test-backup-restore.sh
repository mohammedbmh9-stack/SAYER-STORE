#!/usr/bin/env bash
set -euo pipefail

# This test only creates and drops the explicitly named disposable database below.
DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-5432}"
DB_NAME="${POSTGRES_DB:-sayer_store}"
DB_USER="${POSTGRES_USER:-postgres}"
DB_PASSWORD="${POSTGRES_PASSWORD:?POSTGRES_PASSWORD is required}"
RESTORE_DB="${RESTORE_TEST_DB:-sayer_restore_test}"
BACKUP_FILE="$(mktemp "${TMPDIR:-/tmp}/sayer-restore-test.XXXXXX.dump")"
CREATED_RESTORE_DB=0
export PGPASSWORD="$DB_PASSWORD"

cleanup() {
  rm -f "$BACKUP_FILE"
  if [ "$CREATED_RESTORE_DB" -eq 1 ]; then
    dropdb -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" --if-exists "$RESTORE_DB"
  fi
}
trap cleanup EXIT

if [ "$RESTORE_DB" = "$DB_NAME" ] || [ "$RESTORE_DB" != "sayer_restore_test" ]; then
  echo "Refusing to use a non-disposable restore database name: $RESTORE_DB" >&2
  exit 1
fi

pg_dump -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" -d "$DB_NAME" -Fc -f "$BACKUP_FILE"
test -s "$BACKUP_FILE"
pg_restore --list "$BACKUP_FILE" >/dev/null

# createdb must fail rather than overwrite an existing database.
createdb -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" "$RESTORE_DB"
CREATED_RESTORE_DB=1
pg_restore --exit-on-error -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" -d "$RESTORE_DB" "$BACKUP_FILE"

RESTORED_TABLES="$(psql -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" -d "$RESTORE_DB" -At -v ON_ERROR_STOP=1 -c "SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE';")"
SOURCE_TABLES="$(psql -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" -d "$DB_NAME" -At -v ON_ERROR_STOP=1 -c "SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE';")"
[ "$RESTORED_TABLES" = "$SOURCE_TABLES" ] || {
  echo "Restored table count ($RESTORED_TABLES) differs from source ($SOURCE_TABLES)." >&2
  exit 1
}

RESTORED_ACCOUNTS="$(psql -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" -d "$RESTORE_DB" -At -v ON_ERROR_STOP=1 -c "SELECT count(*) FROM public.accounts WHERE code IN ('1000','1010','1020','1030','1200','1300','2000','4000','5000','6100');")"
[ "$RESTORED_ACCOUNTS" = "10" ] || {
  echo "Expected 10 default accounts after restore, found $RESTORED_ACCOUNTS." >&2
  exit 1
}

echo "PostgreSQL custom-format backup and isolated restore test passed."
