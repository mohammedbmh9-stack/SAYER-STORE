-- Version 2: purchase receiving and accounting constraints for the local store database.
CREATE TABLE IF NOT EXISTS purchases (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
 purchase_number varchar(50) NOT NULL UNIQUE,
 supplier_id uuid NOT NULL REFERENCES suppliers(id),
 warehouse_id uuid NOT NULL REFERENCES warehouses(id),
 status varchar(24) NOT NULL CHECK(status IN('DRAFT','RECEIVED','CANCELLED')),
 subtotal numeric(18,2) NOT NULL CHECK(subtotal>=0),
 discount_amount numeric(18,2) NOT NULL DEFAULT 0 CHECK(discount_amount>=0),
 tax_amount numeric(18,2) NOT NULL DEFAULT 0 CHECK(tax_amount>=0),
 total_amount numeric(18,2) NOT NULL CHECK(total_amount>=0),
 paid_amount numeric(18,2) NOT NULL DEFAULT 0 CHECK(paid_amount>=0),
 currency char(3) NOT NULL DEFAULT 'YER',
 notes text,
 created_by uuid REFERENCES app_users(id),
 accounting_entry_id uuid REFERENCES journal_entries(id),
 idempotency_key varchar(160) NOT NULL UNIQUE,
 created_at timestamptz NOT NULL DEFAULT now(),
 CHECK(paid_amount<=total_amount)
);
CREATE TABLE IF NOT EXISTS purchase_items (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
 purchase_id uuid NOT NULL REFERENCES purchases(id) ON DELETE RESTRICT,
 product_id uuid NOT NULL REFERENCES products(id),
 product_name_snapshot text NOT NULL,
 sku_snapshot text,
 quantity numeric(18,3) NOT NULL CHECK(quantity>0),
 unit_cost numeric(18,2) NOT NULL CHECK(unit_cost>=0),
 discount_amount numeric(18,2) NOT NULL DEFAULT 0 CHECK(discount_amount>=0),
 line_total numeric(18,2) NOT NULL CHECK(line_total>=0)
);
CREATE TABLE IF NOT EXISTS supplier_payments (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
 payment_number varchar(50) NOT NULL UNIQUE,
 supplier_id uuid NOT NULL REFERENCES suppliers(id),
 purchase_id uuid REFERENCES purchases(id),
 payment_method varchar(40) NOT NULL,
 amount numeric(18,2) NOT NULL CHECK(amount>0),
 currency char(3) NOT NULL DEFAULT 'YER',
 paid_by uuid REFERENCES app_users(id),
 notes text,
 idempotency_key varchar(160) UNIQUE,
 created_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS accounting_entry_id uuid REFERENCES journal_entries(id);
ALTER TABLE store_settings ADD COLUMN IF NOT EXISTS identity_version bigint NOT NULL DEFAULT 1;
CREATE INDEX IF NOT EXISTS idx_purchase_supplier_date ON purchases(supplier_id,created_at DESC);
CREATE INDEX IF NOT EXISTS idx_purchase_items_product ON purchase_items(product_id);
CREATE INDEX IF NOT EXISTS idx_supplier_payments_supplier_date ON supplier_payments(supplier_id,created_at DESC);
CREATE INDEX IF NOT EXISTS idx_supplier_payments_purchase ON supplier_payments(purchase_id);

INSERT INTO accounts(code,name_ar,account_type,is_active) VALUES
 ('1000','الصندوق النقدي','ASSET',true),
 ('1010','البنك والتحويلات','ASSET',true),
 ('1020','متحصلات البطاقات','ASSET',true),
 ('1030','وسائل تحصيل أخرى','ASSET',true),
 ('1200','ذمم العملاء','ASSET',true),
 ('1300','المخزون','ASSET',true),
 ('2000','ذمم الموردين','LIABILITY',true),
 ('4000','إيرادات المبيعات','REVENUE',true),
 ('5000','تكلفة البضاعة المباعة','EXPENSE',true),
 ('6100','مصروفات تشغيلية','EXPENSE',true)
ON CONFLICT(code) DO NOTHING;

CREATE OR REPLACE FUNCTION check_posted_journal_balance() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
 v_debit numeric(18,2);
 v_credit numeric(18,2);
BEGIN
 IF NEW.status <> 'POSTED' THEN RETURN NEW; END IF;
 SELECT round(coalesce(sum(debit),0),2),round(coalesce(sum(credit),0),2)
 INTO v_debit,v_credit FROM journal_lines WHERE entry_id=NEW.id;
 IF v_debit <= 0 OR v_debit <> v_credit THEN
  RAISE EXCEPTION 'journal_entry_not_balanced:% debit %, credit %',NEW.entry_number,v_debit,v_credit;
 END IF;
 RETURN NEW;
END;
$$;
DO $$
BEGIN
 IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname='journal_balance_guard') THEN
  CREATE CONSTRAINT TRIGGER journal_balance_guard
  AFTER INSERT OR UPDATE OF status ON journal_entries
  DEFERRABLE INITIALLY DEFERRED
  FOR EACH ROW EXECUTE FUNCTION check_posted_journal_balance();
 END IF;
END $$;
