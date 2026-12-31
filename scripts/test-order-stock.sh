#!/usr/bin/env bash
set -euo pipefail
DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-5432}"
DB_NAME="${POSTGRES_DB:-sayer_store}"
DB_USER="${POSTGRES_USER:-postgres}"
DB_PASSWORD="${POSTGRES_PASSWORD:-test-only-password}"
export PGPASSWORD="$DB_PASSWORD"
PSQL=(psql -X -q -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" -d "$DB_NAME" -v ON_ERROR_STOP=1)
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

read -r ACTOR WAREHOUSE PRODUCT ORDER_A ORDER_B ORDER_C < <("${PSQL[@]}" -At -F ' ' <<'SQL'
SELECT gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),gen_random_uuid(),gen_random_uuid();
SQL
)

"${PSQL[@]}" -v actor="$ACTOR" -v warehouse="$WAREHOUSE" -v product="$PRODUCT" -v oa="$ORDER_A" -v ob="$ORDER_B" -v oc="$ORDER_C" <<'SQL'
INSERT INTO app_users(id,full_name,email,password_hash,role_code)
VALUES (:'actor'::uuid,'Order lifecycle test','order-test-'||:'actor'||'@example.invalid','test-only-hash','SUPER_ADMIN');
INSERT INTO warehouses(id,code,name,is_default) VALUES (:'warehouse'::uuid,'TEST-'||left(:'warehouse',8),'Order test warehouse',false);
INSERT INTO products(id,sku,name,sale_price,cost_price,track_stock)
VALUES (:'product'::uuid,'TEST-'||left(:'product',8),'Order test item',10,5,true);
INSERT INTO warehouse_stock(warehouse_id,product_id,quantity,reserved_quantity)
VALUES (:'warehouse'::uuid,:'product'::uuid,5,0);

-- Creating orders and their lines must not change physical or reserved stock.
INSERT INTO orders(id,order_number,warehouse_id,idempotency_key,status,payment_status,currency,subtotal,total_amount,created_by)
VALUES
 (:'oa'::uuid,'TEST-ORD-'||left(:'oa',8),:'warehouse'::uuid,'test-order-'||:'oa','DRAFT','UNPAID','YER',40,40,:'actor'::uuid),
 (:'ob'::uuid,'TEST-ORD-'||left(:'ob',8),:'warehouse'::uuid,'test-order-'||:'ob','DRAFT','UNPAID','YER',40,40,:'actor'::uuid),
 (:'oc'::uuid,'TEST-ORD-'||left(:'oc',8),:'warehouse'::uuid,'test-order-'||:'oc','DRAFT','UNPAID','YER',30,30,:'actor'::uuid);
INSERT INTO order_items(order_id,product_id,product_name_snapshot,sku_snapshot,quantity,unit_price,unit_cost_snapshot,line_total)
VALUES (:'oa'::uuid,:'product'::uuid,'Order test item','TEST',4,10,5,40),
       (:'ob'::uuid,:'product'::uuid,'Order test item','TEST',4,10,5,40),
       (:'oc'::uuid,:'product'::uuid,'Order test item','TEST',3,10,5,30);
DO $$ BEGIN
 IF (SELECT quantity FROM warehouse_stock WHERE warehouse_id=:'warehouse'::uuid AND product_id=:'product'::uuid) <> 5
 THEN RAISE EXCEPTION 'Order creation unexpectedly changed physical stock'; END IF;
 IF (SELECT reserved_quantity FROM warehouse_stock WHERE warehouse_id=:'warehouse'::uuid AND product_id=:'product'::uuid) <> 0
 THEN RAISE EXCEPTION 'Order creation unexpectedly reserved stock'; END IF;
END $$;
SQL

cat >"$TMP_DIR/reserve.sql" <<'SQL'
BEGIN;
UPDATE warehouse_stock
SET reserved_quantity=reserved_quantity+4,updated_at=now()
WHERE warehouse_id=:'warehouse'::uuid AND product_id=:'product'::uuid
  AND quantity-reserved_quantity>=4;
DO $$ BEGIN
 IF NOT FOUND THEN RAISE EXCEPTION 'Insufficient stock for reservation'; END IF;
END $$;
INSERT INTO stock_reservations(order_id,warehouse_id,product_id,quantity,status)
VALUES (:'order_id'::uuid,:'warehouse'::uuid,:'product'::uuid,4,'ACTIVE');
UPDATE orders SET status='CONFIRMED',updated_at=now() WHERE id=:'order_id'::uuid;
COMMIT;
SQL
set +e
"${PSQL[@]}" -v warehouse="$WAREHOUSE" -v product="$PRODUCT" -v order_id="$ORDER_A" -f "$TMP_DIR/reserve.sql" >"$TMP_DIR/a.log" 2>&1 &
PID_A=$!
"${PSQL[@]}" -v warehouse="$WAREHOUSE" -v product="$PRODUCT" -v order_id="$ORDER_B" -f "$TMP_DIR/reserve.sql" >"$TMP_DIR/b.log" 2>&1 &
PID_B=$!
wait "$PID_A"; STATUS_A=$?
wait "$PID_B"; STATUS_B=$?
set -e
if [[ "$STATUS_A" -eq "$STATUS_B" ]]; then
 echo "Expected exactly one concurrent reservation to succeed; got A=$STATUS_A B=$STATUS_B" >&2
 cat "$TMP_DIR/a.log" "$TMP_DIR/b.log" >&2
 exit 1
fi
if [[ "$STATUS_A" -eq 0 ]]; then WINNER="$ORDER_A"; else WINNER="$ORDER_B"; fi
"${PSQL[@]}" -v warehouse="$WAREHOUSE" -v product="$PRODUCT" -v winner="$WINNER" <<'SQL'
DO $$
DECLARE v_reserved numeric;
BEGIN
 SELECT reserved_quantity INTO v_reserved FROM warehouse_stock WHERE warehouse_id=:'warehouse'::uuid AND product_id=:'product'::uuid;
 IF v_reserved<>4 THEN RAISE EXCEPTION 'Concurrent reservation invariant failed: reserved % expected 4',v_reserved; END IF;
 IF (SELECT count(*) FROM stock_reservations WHERE warehouse_id=:'warehouse'::uuid AND product_id=:'product'::uuid AND status='ACTIVE')<>1
 THEN RAISE EXCEPTION 'Expected exactly one active reservation'; END IF;
END $$;
-- Cancel the winning order and release its reservation.
UPDATE warehouse_stock SET reserved_quantity=reserved_quantity-4
WHERE warehouse_id=:'warehouse'::uuid AND product_id=:'product'::uuid AND reserved_quantity>=4;
UPDATE stock_reservations SET status='RELEASED' WHERE order_id=:'winner'::uuid AND status='ACTIVE';
UPDATE orders SET status='CANCELLED' WHERE id=:'winner'::uuid;
DO $$ BEGIN
 IF (SELECT reserved_quantity FROM warehouse_stock WHERE warehouse_id=:'warehouse'::uuid AND product_id=:'product'::uuid)<>0
 THEN RAISE EXCEPTION 'Cancellation did not release stock'; END IF;
END $$;

-- Confirm and fulfill a fresh order: consume reservation and reduce physical stock once.
UPDATE warehouse_stock SET reserved_quantity=reserved_quantity+3
WHERE warehouse_id=:'warehouse'::uuid AND product_id=:'product'::uuid AND quantity-reserved_quantity>=3;
INSERT INTO stock_reservations(order_id,warehouse_id,product_id,quantity,status)
VALUES (:'oc'::uuid,:'warehouse'::uuid,:'product'::uuid,3,'ACTIVE');
UPDATE orders SET status='CONFIRMED' WHERE id=:'oc'::uuid;
UPDATE warehouse_stock SET quantity=quantity-3,reserved_quantity=reserved_quantity-3
WHERE warehouse_id=:'warehouse'::uuid AND product_id=:'product'::uuid AND quantity>=3 AND reserved_quantity>=3;
INSERT INTO stock_movements(warehouse_id,product_id,movement_type,quantity_delta,quantity_before,quantity_after,reference_type,reference_id,idempotency_key,notes,created_by)
VALUES (:'warehouse'::uuid,:'product'::uuid,'ORDER_FULFILL',-3,5,2,'ORDER',:'oc'::uuid,'TEST-FULFILL-'||:'oc','Order lifecycle integration test',:'actor'::uuid);
UPDATE stock_reservations SET status='CONSUMED' WHERE order_id=:'oc'::uuid AND status='ACTIVE';
UPDATE orders SET status='FULFILLED' WHERE id=:'oc'::uuid;
DO $$ BEGIN
 IF (SELECT quantity FROM warehouse_stock WHERE warehouse_id=:'warehouse'::uuid AND product_id=:'product'::uuid)<>2
 THEN RAISE EXCEPTION 'Fulfillment did not deduct physical stock exactly once'; END IF;
 IF (SELECT reserved_quantity FROM warehouse_stock WHERE warehouse_id=:'warehouse'::uuid AND product_id=:'product'::uuid)<>0
 THEN RAISE EXCEPTION 'Fulfillment left a reservation active'; END IF;
 IF (SELECT status FROM stock_reservations WHERE order_id=:'oc'::uuid) <> 'CONSUMED'
 THEN RAISE EXCEPTION 'Fulfillment reservation status is not CONSUMED'; END IF;
END $$;
SQL

echo "PostgreSQL order stock integration test passed: creation neutrality, concurrent reservation, cancellation release and fulfillment consumption."
