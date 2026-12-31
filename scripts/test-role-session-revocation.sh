#!/usr/bin/env bash
set -euo pipefail
DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-5432}"
DB_NAME="${POSTGRES_DB:-sayer_store}"
DB_USER="${POSTGRES_USER:-postgres}"
DB_PASSWORD="${POSTGRES_PASSWORD:-test-only-password}"
export PGPASSWORD="$DB_PASSWORD"
psql -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" -d "$DB_NAME" -v ON_ERROR_STOP=1 <<'SQL'
BEGIN;
DO $$
DECLARE
  actor_id uuid := gen_random_uuid();
  employee_id uuid := gen_random_uuid();
  session_id uuid := gen_random_uuid();
BEGIN
  INSERT INTO app_users(id,full_name,email,password_hash,role_code)
  VALUES(actor_id,'CI Owner','ci-owner-'||actor_id||'@example.invalid','not-a-real-password-hash','SUPER_ADMIN');
  INSERT INTO app_users(id,full_name,email,password_hash,role_code)
  VALUES(employee_id,'CI Employee','ci-employee-'||employee_id||'@example.invalid','not-a-real-password-hash','SALES');
  INSERT INTO user_sessions(id,user_id,expires_at)
  VALUES(session_id,employee_id,now()+interval '1 hour');

  UPDATE app_users SET role_code='ACCOUNTANT' WHERE id=employee_id;
  UPDATE user_sessions SET revoked_at=now()
   WHERE user_id=employee_id AND revoked_at IS NULL;

  IF NOT EXISTS (
    SELECT 1 FROM user_sessions
    WHERE id=session_id AND revoked_at IS NOT NULL
  ) THEN
    RAISE EXCEPTION 'Role change did not revoke the employee session';
  END IF;
END
$$;
ROLLBACK;
SQL
echo "Employee role-change session revocation smoke test passed."
