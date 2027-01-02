#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://127.0.0.1:8080/api/v1}"
OWNER_EMAIL="owner-http-test@example.com"
OWNER_PASSWORD="Owner-http-test-2027!"
EMPLOYEE_EMAIL="employee-http-test@example.com"
EMPLOYEE_PASSWORD="Employee-http-test-2027!"
BOOTSTRAP_TOKEN="${BOOTSTRAP_TOKEN:-sayer-http-integration-bootstrap-token-2027}"

request() {
  local method="$1" path="$2" token="${3:-}" body="${4:-}"
  printf '> HTTP %s %s\\n' "$method" "$path" >&2
  local args=(-sS -o /tmp/sayer-auth-response.json -w '%{http_code}' -X "$method" "$BASE_URL$path" -H 'Content-Type: application/json')
  if [[ -n "$token" ]]; then args+=(-H "Authorization: Bearer $token"); fi
  if [[ -n "$body" ]]; then args+=(-d "$body"); fi
  HTTP_STATUS="$(curl "${args[@]}")"
  RESPONSE="$(cat /tmp/sayer-auth-response.json)"
}

assert_status() {
  if [[ "$HTTP_STATUS" != "$1" ]]; then
    echo "Expected HTTP $1, got $HTTP_STATUS: $RESPONSE" >&2
    exit 1
  fi
}

request POST /setup/owner "" "$(jq -nc --arg n 'HTTP Test Owner' --arg e "$OWNER_EMAIL" --arg p "$OWNER_PASSWORD" --arg b "$BOOTSTRAP_TOKEN" '{fullName:$n,email:$e,password:$p,bootstrapToken:$b}')"
assert_status 200
OWNER_ID="$(jq -er '.id' <<<"$RESPONSE")"
OWNER_TOKEN="$(jq -er '.token' <<<"$RESPONSE")"

request POST /auth/login "" "$(jq -nc --arg e "$OWNER_EMAIL" --arg p "$OWNER_PASSWORD" '{identifier:$e,password:$p}')"
assert_status 200
OWNER_TOKEN="$(jq -er '.token' <<<"$RESPONSE")"

# Accounting integration: verify non-default expense accounts, idempotent replay,
# changed-payload rejection, and financial summary reconciliation.
EXPENSE_DATE="$(date +%F)"
EXPENSE_KEY="http-expense-idempotency-2027"
request GET /accounts/expenses "$OWNER_TOKEN"
assert_status 200
jq -e '.items | any(.code == "6200") and (all(.code != "5000"))' <<<"$RESPONSE" >/dev/null
EXPENSE_BODY="$(jq -nc --arg d "$EXPENSE_DATE" --arg k "$EXPENSE_KEY" '{expenseCode:"6200",amount:12.34,description:"HTTP accounting integrity test",expenseDate:$d,paymentMethod:"cash",idempotencyKey:$k}')"
request POST /expenses "$OWNER_TOKEN" "$EXPENSE_BODY"
assert_status 200
EXPENSE_ID="$(jq -er '.expenseId' <<<"$RESPONSE")"
EXPENSE_JOURNAL_ID="$(jq -er '.journalEntryId' <<<"$RESPONSE")"
EXPENSE_NUMBER="$(jq -er '.expenseNumber' <<<"$RESPONSE")"
request POST /expenses "$OWNER_TOKEN" "$EXPENSE_BODY"
assert_status 200
[[ "$(jq -r '.replayed' <<<"$RESPONSE")" == "true" ]]
[[ "$(jq -r '.expenseId' <<<"$RESPONSE")" == "$EXPENSE_ID" ]]
[[ "$(jq -r '.journalEntryId' <<<"$RESPONSE")" == "$EXPENSE_JOURNAL_ID" ]]
CHANGED_EXPENSE_BODY="$(jq -nc --arg d "$EXPENSE_DATE" --arg k "$EXPENSE_KEY" '{expenseCode:"6200",amount:13.34,description:"Changed payload must be rejected",expenseDate:$d,paymentMethod:"cash",idempotencyKey:$k}')"
request POST /expenses "$OWNER_TOKEN" "$CHANGED_EXPENSE_BODY"
assert_status 409
request GET /expenses "$OWNER_TOKEN"
assert_status 200
[[ "$(jq --arg id "$EXPENSE_ID" '[.items[] | select(.id == $id)] | length' <<<"$RESPONSE")" == "1" ]]
request GET "/reports/summary?from=$EXPENSE_DATE&to=$EXPENSE_DATE" "$OWNER_TOKEN"
assert_status 200
[[ "$(jq -r '.operatingExpenses' <<<"$RESPONSE")" == "12.34" ]]
[[ "$(jq -r '.netProfit' <<<"$RESPONSE")" == "-12.34" ]]


# Sales and purchase idempotency integration: create isolated HTTP fixtures, then
# verify replay does not duplicate orders, stock movements, purchases or ledger effects.
WAREHOUSE_ID="10000000-0000-0000-0000-000000000001"
psql -v ON_ERROR_STOP=1 -c "INSERT INTO warehouses(id,code,name,is_default,is_active) VALUES ('$WAREHOUSE_ID','HTTP-IDEMPOTENCY-WH','HTTP Idempotency Warehouse',true,true) ON CONFLICT (id) DO NOTHING" >/dev/null
request POST /products "$OWNER_TOKEN" '{"sku":"HTTP-IDEMPOTENCY-PRODUCT","name":"HTTP Idempotency Product","costPrice":4,"salePrice":10,"unitName":"piece","minStock":0,"trackStock":true}'
assert_status 201
PRODUCT_ID="$(jq -er '.id' <<<"$RESPONSE")"
request POST /suppliers "$OWNER_TOKEN" '{"name":"HTTP Idempotency Supplier"}'
assert_status 201
SUPPLIER_ID="$(jq -er '.id' <<<"$RESPONSE")"

request POST /inventory/adjustments "$OWNER_TOKEN" "$(jq -nc --arg w "$WAREHOUSE_ID" --arg p "$PRODUCT_ID" '{warehouseId:$w,productId:$p,quantityDelta:10,notes:"Initial HTTP idempotency test stock",idempotencyKey:"http-sale-stock-seed-2027"}')"
assert_status 200
[[ "$(jq -r '.status' <<<"$RESPONSE")" == "applied" ]]

SALE_KEY="http-sale-idempotency-2027"
SALE_BODY="$(jq -nc --arg w "$WAREHOUSE_ID" --arg p "$PRODUCT_ID" --arg k "$SALE_KEY" '{warehouseId:$w,paidAmount:20,paymentMethod:"cash",items:[{productId:$p,quantity:2}],idempotencyKey:$k}')"
request POST /sales "$OWNER_TOKEN" "$SALE_BODY"
assert_status 200
SALE_ORDER_ID="$(jq -er '.orderId' <<<"$RESPONSE")"
[[ "$(jq -r '.replayed' <<<"$RESPONSE")" == "false" ]]
request POST /sales "$OWNER_TOKEN" "$SALE_BODY"
assert_status 200
[[ "$(jq -r '.replayed' <<<"$RESPONSE")" == "true" ]]
[[ "$(jq -r '.orderId' <<<"$RESPONSE")" == "$SALE_ORDER_ID" ]]
CHANGED_SALE_BODY="$(jq -nc --arg w "$WAREHOUSE_ID" --arg p "$PRODUCT_ID" --arg k "$SALE_KEY" '{warehouseId:$w,paidAmount:30,paymentMethod:"cash",items:[{productId:$p,quantity:3}],idempotencyKey:$k}')"
request POST /sales "$OWNER_TOKEN" "$CHANGED_SALE_BODY"
assert_status 409
request GET /inventory/stock "$OWNER_TOKEN"
assert_status 200
[[ "$(jq -r --arg p "$PRODUCT_ID" '[.items[] | select(.productId == $p)][0].quantity' <<<"$RESPONSE")" == "8.000" ]]
request GET /sales "$OWNER_TOKEN"
assert_status 200
[[ "$(jq --arg id "$SALE_ORDER_ID" '[.items[] | select(.id == $id)] | length' <<<"$RESPONSE")" == "1" ]]

PURCHASE_KEY="http-purchase-idempotency-2027"
PURCHASE_BODY="$(jq -nc --arg s "$SUPPLIER_ID" --arg w "$WAREHOUSE_ID" --arg p "$PRODUCT_ID" --arg k "$PURCHASE_KEY" '{supplierId:$s,warehouseId:$w,paidAmount:20,discountAmount:0,paymentMethod:"cash",items:[{productId:$p,quantity:5,unitCost:4}],idempotencyKey:$k,notes:"HTTP purchase idempotency test"}')"
request POST /purchases/receive "$OWNER_TOKEN" "$PURCHASE_BODY"
assert_status 200
PURCHASE_ID="$(jq -er '.purchaseId' <<<"$RESPONSE")"
[[ "$(jq -r '.replayed' <<<"$RESPONSE")" == "false" ]]
request POST /purchases/receive "$OWNER_TOKEN" "$PURCHASE_BODY"
assert_status 200
[[ "$(jq -r '.replayed' <<<"$RESPONSE")" == "true" ]]
[[ "$(jq -r '.purchaseId' <<<"$RESPONSE")" == "$PURCHASE_ID" ]]
CHANGED_PURCHASE_BODY="$(jq -nc --arg s "$SUPPLIER_ID" --arg w "$WAREHOUSE_ID" --arg p "$PRODUCT_ID" --arg k "$PURCHASE_KEY" '{supplierId:$s,warehouseId:$w,paidAmount:24,discountAmount:0,paymentMethod:"cash",items:[{productId:$p,quantity:6,unitCost:4}],idempotencyKey:$k,notes:"Changed purchase payload"}')"
request POST /purchases/receive "$OWNER_TOKEN" "$CHANGED_PURCHASE_BODY"
assert_status 409
request GET /inventory/stock "$OWNER_TOKEN"
assert_status 200
[[ "$(jq -r --arg p "$PRODUCT_ID" '[.items[] | select(.productId == $p)][0].quantity' <<<"$RESPONSE")" == "13.000" ]]
request GET /purchases "$OWNER_TOKEN"
assert_status 200
[[ "$(jq --arg id "$PURCHASE_ID" '[.items[] | select(.id == $id)] | length' <<<"$RESPONSE")" == "1" ]]

request GET /auth/me "$OWNER_TOKEN"
assert_status 200
[[ "$(jq -r '.role' <<<"$RESPONSE")" == "SUPER_ADMIN" ]]

request POST /employees "$OWNER_TOKEN" "$(jq -nc --arg n 'HTTP Test Employee' --arg e "$EMPLOYEE_EMAIL" --arg p "$EMPLOYEE_PASSWORD" '{fullName:$n,email:$e,username:"http-test-employee",phone:null,password:$p,role:"SALES",employeeCode:"HTTP-TEST-001",jobTitle:"Sales"}')"
assert_status 201
EMPLOYEE_ID="$(jq -er '.userId' <<<"$RESPONSE")"

request POST /auth/login "" "$(jq -nc --arg e "$EMPLOYEE_EMAIL" --arg p "$EMPLOYEE_PASSWORD" '{identifier:$e,password:$p}')"
assert_status 200
EMPLOYEE_TOKEN="$(jq -er '.token' <<<"$RESPONSE")"

request GET /auth/me "$EMPLOYEE_TOKEN"
assert_status 200
[[ "$(jq -r '.role' <<<"$RESPONSE")" == "SALES" ]]

# RBAC: SALES must not access employee administration or mutate employee accounts.
request GET /employees "$EMPLOYEE_TOKEN"
assert_status 403
request POST /employees "$EMPLOYEE_TOKEN" "$(jq -nc --arg n 'Forbidden Employee' --arg e 'forbidden-employee@example.com' --arg p 'Forbidden-employee-2027!' '{fullName:$n,email:$e,username:"forbidden-employee",phone:null,password:$p,role:"SALES",employeeCode:"FORBIDDEN-001",jobTitle:"Sales"}')"
assert_status 403
request PATCH "/employees/$EMPLOYEE_ID/status" "$EMPLOYEE_TOKEN" '{"active":false}'
assert_status 403
request PATCH "/employees/$EMPLOYEE_ID/role" "$EMPLOYEE_TOKEN" '{"role":"WAREHOUSE"}'
assert_status 403

# The owner can create an ADMIN; an ADMIN still cannot grant or change roles.
request POST /employees "$OWNER_TOKEN" "$(jq -nc --arg n 'HTTP Test Admin' --arg e 'admin-http-test@example.com' --arg p 'Admin-http-test-2027!' '{fullName:$n,email:$e,username:"http-test-admin",phone:null,password:$p,role:"ADMIN",employeeCode:"HTTP-ADMIN-001",jobTitle:"Administrator"}')"
assert_status 201
ADMIN_ID="$(jq -er '.userId' <<<"$RESPONSE")"
request POST /auth/login "" '{"identifier":"admin-http-test@example.com","password":"Admin-http-test-2027!"}'
assert_status 200
ADMIN_TOKEN="$(jq -er '.token' <<<"$RESPONSE")"
request GET /employees "$ADMIN_TOKEN"
assert_status 200
request POST /employees "$ADMIN_TOKEN" "$(jq -nc --arg n 'Forbidden Admin Grant' --arg e 'forbidden-admin-grant@example.com' --arg p 'Forbidden-admin-2027!' '{fullName:$n,email:$e,username:"forbidden-admin-grant",phone:null,password:$p,role:"ADMIN",employeeCode:"FORBIDDEN-ADMIN-001",jobTitle:"Administrator"}')"
assert_status 403
request PATCH "/employees/$EMPLOYEE_ID/role" "$ADMIN_TOKEN" '{"role":"ADMIN"}'
assert_status 403

# Authorized order transitions must reject malformed UUIDs as client errors, not database errors.
request POST /orders/not-a-uuid/cancel "$ADMIN_TOKEN"
assert_status 400
request POST /orders/not-a-uuid/fulfill "$ADMIN_TOKEN"
assert_status 400

# Commerce and inventory RBAC: SALES can create sales/orders but cannot fulfill or adjust stock.
request GET /products "$EMPLOYEE_TOKEN"
assert_status 200
request GET /sales "$EMPLOYEE_TOKEN"
assert_status 200
request GET /inventory/stock "$EMPLOYEE_TOKEN"
assert_status 403
request POST "/orders/00000000-0000-0000-0000-000000000001/fulfill" "$EMPLOYEE_TOKEN"
assert_status 403
request POST /sales "$EMPLOYEE_TOKEN" '{"warehouseId":"00000000-0000-0000-0000-000000000001","paidAmount":0,"paymentMethod":"cash","items":[],"idempotencyKey":"http-empty-sale-test-2027"}'
assert_status 400

# Warehouse role can inspect stock and fulfill orders, but cannot create sales/orders.
request POST /employees "$OWNER_TOKEN" "$(jq -nc --arg n 'HTTP Test Warehouse' --arg e 'warehouse-http-test@example.com' --arg p 'Warehouse-http-test-2027!' '{fullName:$n,email:$e,username:"http-test-warehouse",phone:null,password:$p,role:"WAREHOUSE",employeeCode:"HTTP-WH-001",jobTitle:"Warehouse"}')"
assert_status 201
request POST /auth/login "" '{"identifier":"warehouse-http-test@example.com","password":"Warehouse-http-test-2027!"}'
assert_status 200
WAREHOUSE_TOKEN="$(jq -er '.token' <<<"$RESPONSE")"
request GET /inventory/stock "$WAREHOUSE_TOKEN"
assert_status 200
request POST /orders "$WAREHOUSE_TOKEN" '{}'
assert_status 403
request POST /sales "$WAREHOUSE_TOKEN" '{}'
assert_status 403

# The owner account itself must never be disabled or demoted through employee endpoints.
request PATCH "/employees/$OWNER_ID/status" "$OWNER_TOKEN" '{"active":false}'
assert_status 409
request PATCH "/employees/$OWNER_ID/role" "$OWNER_TOKEN" '{"role":"SALES"}'
assert_status 409

request PATCH "/employees/$EMPLOYEE_ID/status" "$OWNER_TOKEN" '{"active":false}'
assert_status 200

request GET /auth/me "$EMPLOYEE_TOKEN"
assert_status 401

request POST /auth/logout "$OWNER_TOKEN"
assert_status 200

request GET /auth/me "$OWNER_TOKEN"
assert_status 401

echo "HTTP authentication/RBAC/accounting integration tests passed: owner setup/login, expense account filtering, expense idempotency replay and payload conflict, financial summary reconciliation, employee login, role restrictions, malformed order ID validation, owner protection, deactivation revocation and logout revocation."
