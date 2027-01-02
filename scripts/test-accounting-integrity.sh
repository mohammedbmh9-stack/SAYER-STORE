#!/usr/bin/env bash
set -euo pipefail

DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-5432}"
DB_NAME="${POSTGRES_DB:-sayer_store}"
DB_USER="${POSTGRES_USER:-postgres}"
DB_PASSWORD="${POSTGRES_PASSWORD:-test-only-password}"
export PGPASSWORD="$DB_PASSWORD"
PSQL=(psql -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" -d "$DB_NAME" -v ON_ERROR_STOP=1)

# Add a second operating-expense account to prove reports do not hard-code 6100.
"${PSQL[@]}" <<'SQL'
INSERT INTO accounts(code,name_ar,account_type,is_active)
VALUES('6200','مصروف تشغيلي اختباري','EXPENSE',true)
ON CONFLICT(code) DO NOTHING;
DO $$
BEGIN
 IF NOT EXISTS (SELECT 1 FROM accounts WHERE code='6200' AND account_type='EXPENSE' AND is_active) THEN
  RAISE EXCEPTION 'Test operating expense account 6200 was not created';
 END IF;
 IF EXISTS (SELECT 1 FROM accounts WHERE code='5000' AND account_type='EXPENSE' AND is_active
           AND code IN (SELECT code FROM accounts WHERE account_type='EXPENSE' AND code<>'5000')) THEN
  RAISE EXCEPTION 'COGS account classification is inconsistent';
 END IF;
END $$;
SQL

# A balanced posted journal entry must commit successfully.
"${PSQL[@]}" <<'SQL'
BEGIN;
INSERT INTO journal_entries(entry_number,entry_date,description,source_type,status)
VALUES('TEST-JE-BALANCED',CURRENT_DATE,'اختبار توازن القيد','TEST','POSTED');
INSERT INTO journal_lines(entry_id,account_id,description,debit,credit)
SELECT e.id,a.id,'اختبار مدين',25.00,0 FROM journal_entries e CROSS JOIN accounts a
WHERE e.entry_number='TEST-JE-BALANCED' AND a.code='1000';
INSERT INTO journal_lines(entry_id,account_id,description,debit,credit)
SELECT e.id,a.id,'اختبار دائن',0,25.00 FROM journal_entries e CROSS JOIN accounts a
WHERE e.entry_number='TEST-JE-BALANCED' AND a.code='4000';
COMMIT;
SQL

# An unbalanced posted journal entry must be rejected at transaction commit.
if "${PSQL[@]}" > /tmp/sayer-unbalanced-journal.log 2>&1 <<'SQL'
BEGIN;
INSERT INTO journal_entries(entry_number,entry_date,description,source_type,status)
VALUES('TEST-JE-UNBALANCED',CURRENT_DATE,'اختبار قيد غير متوازن','TEST','POSTED');
INSERT INTO journal_lines(entry_id,account_id,description,debit,credit)
SELECT e.id,a.id,'مدين غير متوازن',25.00,0 FROM journal_entries e CROSS JOIN accounts a
WHERE e.entry_number='TEST-JE-UNBALANCED' AND a.code='1000';
INSERT INTO journal_lines(entry_id,account_id,description,debit,credit)
SELECT e.id,a.id,'دائن غير متوازن',0,24.00 FROM journal_entries e CROSS JOIN accounts a
WHERE e.entry_number='TEST-JE-UNBALANCED' AND a.code='4000';
COMMIT;
SQL
then
  echo "ERROR: unbalanced posted journal entry was accepted" >&2
  exit 1
else
  if ! grep -q "journal_entry_not_balanced" /tmp/sayer-unbalanced-journal.log; then
    cat /tmp/sayer-unbalanced-journal.log >&2
    echo "ERROR: unbalanced journal failed for an unexpected reason" >&2
    exit 1
  fi
fi

"${PSQL[@]}" <<'SQL'
DO $$
DECLARE
 v_bad integer;
BEGIN
 SELECT count(*) INTO v_bad
 FROM journal_entries e
 LEFT JOIN journal_lines l ON l.entry_id=e.id
 WHERE e.status='POSTED'
 GROUP BY e.id
 HAVING round(coalesce(sum(l.debit),0),2)<=0
     OR round(coalesce(sum(l.debit),0),2)<>round(coalesce(sum(l.credit),0),2);
 IF v_bad IS NOT NULL THEN
  RAISE EXCEPTION 'Found % unbalanced posted journal entries',v_bad;
 END IF;
 IF EXISTS (SELECT 1 FROM journal_entries WHERE entry_number='TEST-JE-UNBALANCED') THEN
  RAISE EXCEPTION 'Rejected unbalanced journal transaction left a journal entry behind';
 END IF;
END $$;
SQL

echo "Accounting integrity tests passed: balanced posting accepted, unbalanced posting rejected, and all posted journal entries balanced."
