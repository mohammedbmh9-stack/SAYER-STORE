#!/usr/bin/env bash
set -euo pipefail
DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-5432}"
DB_NAME="${POSTGRES_DB:-sayer_store}"
DB_USER="${POSTGRES_USER:-postgres}"
DB_PASSWORD="${POSTGRES_PASSWORD:-test-only-password}"
export PGPASSWORD="$DB_PASSWORD"
PSQL=(psql -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" -d "$DB_NAME" -v ON_ERROR_STOP=1)

for migration in \
  server/src/main/resources/db/migration/V1__initial_schema.sql \
  server/src/main/resources/db/migration/V2__purchases_and_accounting.sql \
  server/src/main/resources/db/migration/V3__rbac_employees_sessions.sql \
  server/src/main/resources/db/migration/V4__order_lifecycle_foundation.sql; do
  "${PSQL[@]}" -f "$migration"
done

# Verify migrations are repeatable against the same database.
for migration in \
  server/src/main/resources/db/migration/V1__initial_schema.sql \
  server/src/main/resources/db/migration/V2__purchases_and_accounting.sql \
  server/src/main/resources/db/migration/V3__rbac_employees_sessions.sql \
  server/src/main/resources/db/migration/V4__order_lifecycle_foundation.sql; do
  "${PSQL[@]}" -f "$migration"
done

"${PSQL[@]}" <<'SQL'
DO $$
DECLARE
    v_missing text;
    v_account_count integer;
BEGIN
    SELECT string_agg(required.name, ', ')
    INTO v_missing
    FROM (VALUES
        ('app_users'), ('store_settings'), ('roles'), ('permissions'), ('role_permissions'),
        ('user_sessions'), ('employees'), ('auth_login_attempts'), ('products'), ('categories'),
        ('warehouses'), ('warehouse_stock'), ('stock_movements'), ('customers'), ('suppliers'),
        ('orders'), ('order_items'), ('purchases'), ('purchase_items'), ('supplier_payments'),
        ('payments'), ('payment_wallets'), ('shipments'), ('accounts'), ('journal_entries'),
        ('journal_lines'), ('expenses'), ('audit_logs'), ('idempotency_keys')
    ) AS required(name)
    WHERE to_regclass('public.' || required.name) IS NULL;

    IF v_missing IS NOT NULL THEN
        RAISE EXCEPTION 'Required database tables missing: %', v_missing;
    END IF;

    SELECT count(*) INTO v_account_count
    FROM public.accounts
    WHERE code IN ('1000','1010','1020','1030','1200','1300','2000','4000','5000','6100');
    IF v_account_count <> 10 THEN
        RAISE EXCEPTION 'Expected 10 default accounts, found %', v_account_count;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname='journal_balance_guard' AND NOT tgisinternal) THEN
        RAISE EXCEPTION 'Deferred journal balance trigger missing';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM public.permissions WHERE code='employees.manage') THEN
        RAISE EXCEPTION 'RBAC permission seed missing';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema='public' AND table_name='orders' AND column_name='warehouse_id'
    ) OR NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema='public' AND table_name='orders' AND column_name='idempotency_key'
    ) THEN
        RAISE EXCEPTION 'Order lifecycle columns missing';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='public' AND indexname='uq_orders_idempotency_key') THEN
        RAISE EXCEPTION 'Order idempotency unique index missing';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='public' AND indexname='uq_stock_reservations_active') THEN
        RAISE EXCEPTION 'Active stock reservation uniqueness missing';
    END IF;

    IF to_regclass('public.order_status_history') IS NULL THEN
        RAISE EXCEPTION 'Order status history table missing';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM public.permissions WHERE code='orders.confirm') THEN
        RAISE EXCEPTION 'Order confirmation permission missing';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM public.role_permissions
        WHERE role_code='SUPER_ADMIN' AND permission_code='backup.manage'
    ) THEN
        RAISE EXCEPTION 'SUPER_ADMIN permission grant missing';
    END IF;
END
$$;
SQL
echo "PostgreSQL 17 V1-V4 migration smoke test passed."
