-- Version 4: prepare durable order lifecycle, checkout idempotency and stock reservation invariants.
ALTER TABLE orders
 ADD COLUMN IF NOT EXISTS warehouse_id uuid REFERENCES warehouses(id),
 ADD COLUMN IF NOT EXISTS idempotency_key varchar(160);

CREATE UNIQUE INDEX IF NOT EXISTS uq_orders_idempotency_key
 ON orders(idempotency_key)
 WHERE idempotency_key IS NOT NULL;

-- A single active reservation per order/product/warehouse; historical RELEASED/CONSUMED
-- rows remain available for audit and reconciliation.
CREATE UNIQUE INDEX IF NOT EXISTS uq_stock_reservations_active
 ON stock_reservations(order_id,warehouse_id,product_id)
 WHERE status='ACTIVE';

CREATE INDEX IF NOT EXISTS idx_stock_reservations_active_product
 ON stock_reservations(warehouse_id,product_id,order_id)
 WHERE status='ACTIVE';

CREATE INDEX IF NOT EXISTS idx_orders_status_created
 ON orders(status,created_at DESC);

CREATE TABLE IF NOT EXISTS order_status_history (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
 order_id uuid NOT NULL REFERENCES orders(id) ON DELETE RESTRICT,
 previous_status varchar(32),
 new_status varchar(32) NOT NULL,
 changed_by uuid REFERENCES app_users(id),
 reason text,
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_order_status_history_order
 ON order_status_history(order_id,created_at DESC);

INSERT INTO permissions(code,name_ar) VALUES
 ('orders.read','عرض الطلبات'),
 ('orders.manage','إدارة الطلبات'),
 ('orders.confirm','تأكيد الطلبات'),
 ('orders.cancel','إلغاء الطلبات'),
 ('orders.fulfill','تجهيز وتسليم الطلبات')
ON CONFLICT(code) DO NOTHING;

INSERT INTO role_permissions(role_code,permission_code)
SELECT 'SUPER_ADMIN',code FROM permissions
WHERE code IN ('orders.read','orders.manage','orders.confirm','orders.cancel','orders.fulfill')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions(role_code,permission_code) VALUES
 ('ADMIN','orders.read'),('ADMIN','orders.manage'),('ADMIN','orders.confirm'),
 ('ADMIN','orders.cancel'),('ADMIN','orders.fulfill'),
 ('SALES','orders.read'),('SALES','orders.manage'),('SALES','orders.confirm'),
 ('WAREHOUSE','orders.read'),('WAREHOUSE','orders.fulfill'),
 ('ACCOUNTANT','orders.read')
ON CONFLICT DO NOTHING;
