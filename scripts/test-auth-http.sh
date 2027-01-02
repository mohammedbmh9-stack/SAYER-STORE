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
OWNER_TOKEN="$(jq -er '.token' <<<"$RESPONSE")"

request POST /auth/login "" "$(jq -nc --arg e "$OWNER_EMAIL" --arg p "$OWNER_PASSWORD" '{identifier:$e,password:$p}')"
assert_status 200
OWNER_TOKEN="$(jq -er '.token' <<<"$RESPONSE")"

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

request PATCH "/employees/$EMPLOYEE_ID/status" "$OWNER_TOKEN" '{"active":false}'
assert_status 200

request GET /auth/me "$EMPLOYEE_TOKEN"
assert_status 401

request POST /auth/logout "$OWNER_TOKEN"
assert_status 200

request GET /auth/me "$OWNER_TOKEN"
assert_status 401

echo "HTTP authentication integration tests passed: owner setup/login, current identity, employee login, deactivation revocation, logout revocation."
