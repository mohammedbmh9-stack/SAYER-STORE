# SAYER STORE Local — Project Status

Last reviewed: 2026-12-31

## Evidence-based status

| Area | State | Evidence / next work |
|---|---|---|
| Native Android project | BUILD VERIFIED | Kotlin + Jetpack Compose project is present. GitHub Actions run for commit 306dda20c00fda36a02bd76c99ec77dfad581a37 successfully completed `:app:assembleDebug`. This is a CI build, not a physical-device acceptance test. |
| Gradle build entry point | BLOCKED FOR LOCAL IDE IMPORT | No `gradlew` or `gradle/wrapper/gradle-wrapper.properties` was found on the inspected branch. CI installs Gradle 8.13 directly, so CI success does not prove Code On The Go can build the project. Add and verify a checked-in Gradle Wrapper. |
| Automated build workflow | VERIFIED | `.github/workflows/verify.yml` successfully compiled Android and Ktor on the current branch head. |
| Android + database CI | VERIFIED | `.github/workflows/android-ci.yml` passed Android APK assembly, Ktor server build, and PostgreSQL 17 schema/migration smoke test on the current branch head. |
| Local Ktor service | BUILD VERIFIED; FUNCTIONAL TESTS INCOMPLETE | Health, setup, login, employee, dashboard, product, category, warehouse, supplier, sales, purchases, expenses and summary-report routes are present. Runtime endpoint coverage and acceptance tests remain incomplete. |
| PostgreSQL local schema | MIGRATION SMOKE TEST VERIFIED | V1–V3 previously passed the disposable PostgreSQL 17 CI schema test. V4 adds order lifecycle foundations (warehouse binding, checkout idempotency, active-reservation uniqueness and status history); V4 is committed but its CI execution is still pending. Startup now refuses pending or uninitialized migrations by default. Schema changes require an explicit `ALLOW_SCHEMA_MIGRATIONS=true` opt-in after a verified backup and review; reset the setting to false after the controlled migration. |
| Supabase cloud project | LEGACY/CLOUD DATA — DO NOT USE AS LOCAL RUNTIME | Separate cloud project is ACTIVE_HEALTHY. Inspection found 21 recorded cloud migrations, 25 public tables, two active Edge Functions, and existing setup/profile/employee/warehouse/account records. No cloud schema or data was modified during this review. Preserve this project and its records until an explicit export/reconciliation plan is approved; it is not the local LAN PostgreSQL server. |
| First owner provisioning | IMPLEMENTED IN CODE; NOT ACCEPTANCE TESTED | One-time bootstrap token, password hashing and owner session creation exist. Must be tested against a disposable PostgreSQL instance. |
| Authentication | IN PROGRESS | JWT + server-side session check and login throttling exist. Password reset, session/device administration and full security tests remain. |
| Authorization/RBAC | IN PROGRESS | Permission catalog and role checks exist for several routes. Audit every endpoint and protect owner/admin escalation and self-lockout cases. |
| Store identity setup | IN PROGRESS | Store name and three HEX colors are saved centrally. Store image upload/crop, complete identity retrieval and cross-device live refresh are not complete. |
| Product/category CRUD | IN PROGRESS | Create and read flows exist. Update, archive, barcode/image management, search/filter/pagination and complete category lifecycle remain. |
| Inventory engine | IN PROGRESS | Stock and movement schema/read routes exist. Full audited adjustments, transfers, stocktakes and concurrency/idempotency tests remain. |
| Sales/POS and orders | IN PROGRESS — ORDER API IMPLEMENTED, CI PENDING | Added authenticated order listing and creation APIs plus permission-guarded confirm/cancel/fulfill transitions. Order creation stores item snapshots and idempotency response without changing stock. Confirmation reserves stock using conditional atomic updates; cancellation releases active reservations; fulfillment consumes reservations and records stock movements. These Kotlin changes have not yet passed the current CI build, and A PostgreSQL integration script now exercises stock-neutral order creation, two competing reservations against insufficient stock, cancellation release and fulfillment consumption; it is wired into CI, but its first run and the latest Kotlin compile are still pending. This SQL-level test does not replace HTTP/Ktor endpoint tests. Payment-proof review, customer self-checkout and shipping remain outstanding. |
| Purchases/suppliers | IN PROGRESS | Multi-item purchase receiving and supplier endpoints exist. Full supplier statement/return workflows remain. |
| Accounting | IN PROGRESS | Expense posting and sales/purchase ledger integration are represented in current source history. Full account management, reconciliations, statements and audit verification remain. |
| Excel/CSV/PDF | NOT STARTED | No complete importer/exporter or report document pipeline verified. |
| Room cache | IN PROGRESS | Generic resource cache database exists. It is not yet integrated as a consistent offline repository for all screens. |
| WebSocket notifications | NOT STARTED | Not implemented in the inspected application source. |
| Backup/restore | INTEGRATION TEST ADDED; CI PENDING | `scripts/test-backup-restore.sh` now creates a custom-format PostgreSQL dump, restores it into a strictly named disposable database, compares table counts and checks seeded ledger accounts. `scripts/restore.sh` validates the archive and checksum before downtime, stops API writes, creates a verified pre-restore backup, and leaves API stopped if destructive restore fails. The new CI run has not completed yet; no production restore has been run. |
| LAN HTTPS | BLOCKED | Private CA/server certificate provisioning and trust installation have not been tested on real Android devices. |
| Real device / multi-device tests | BLOCKED | Requires a running local server, PostgreSQL host, LAN and physical devices. |
| Replit workspace | NOT VERIFIED | The connected Replit Agent did not return an inspection response after two attempts. Do not assume it is synchronized with this native Android repository or use it to replace the Android source with a web/Expo project. |

## Safety and release gates

- No Firebase dependency is part of the intended local-network architecture.
- Do not connect Android directly to PostgreSQL.
- Do not use the Supabase cloud project as the local-network production database.
- Do not delete, reset, migrate, or overwrite the existing Supabase cloud project or its data as part of the local rebuild.
- Do not treat successful compilation or schema smoke tests as proof that business workflows are functionally complete.
- Do not mark a requirement TESTED without a reproducible test and evidence.
- Do not deploy migrations to a store database without a verified backup and restore plan.
- Do not publish an APK as release-ready until the current source builds, the critical workflows pass, and LAN TLS is verified.
- Do not claim multi-device synchronization until server-side conflict, reconnect and duplicate-request tests pass.

## Immediate next engineering tasks

1. Verify the current Ktor/Android CI build and V4 PostgreSQL migration test. Then add PostgreSQL-backed integration tests for concurrent reservations, cancellation release, fulfillment consumption and duplicate idempotency replay.
2. Add the Gradle Wrapper and verify Android/Ktor build from the wrapper in CI and Code On The Go.
3. Add automated PostgreSQL/Ktor integration tests for owner provisioning, login/session revocation, RBAC, sales, purchases, inventory and balanced journal posting. At present, the repository contains schema and backup/restore shell integration tests, but no Kotlin unit/API test suite was found.
4. Audit all Ktor routes for permission enforcement, validation, idempotency and consistent error responses.
5. Complete store identity image upload and identity retrieval/synchronization.
6. Integrate Room cache into repositories with explicit stale/offline states.
7. Implement stock transfers, stocktakes, returns, payment proof review and shipping.
8. Implement Excel/CSV import/export and PDF reporting.
9. Implement WebSocket events and reconnect/polling fallback.
10. Execute backup/restore and real multi-device LAN acceptance tests.
11. Keep Supabase cloud records preserved and separate; create a verified export plan before considering any legacy data migration.
