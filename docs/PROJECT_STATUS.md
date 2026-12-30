# SAYER STORE Local — Project Status

Last reviewed: 2026-12-30

## Evidence-based status

| Area | State | Evidence / next work |
|---|---|---|
| Native Android project | IN PROGRESS | Kotlin + Jetpack Compose project files are present. A full Android build has not yet been verified for the current branch head. |
| Gradle build entry point | BLOCKED | No `gradlew` or `gradle/wrapper/gradle-wrapper.properties` was found on the inspected branch. Add a checked-in Gradle Wrapper before treating Code On The Go import/build as ready. |
| Automated build workflow | ADDED — NOT VERIFIED | `.github/workflows/verify.yml` was added to compile Android and Ktor. GitHub returned no workflow run for the new commit at review time. |
| Local Ktor service | IN PROGRESS | Health, setup, login, employee, dashboard, product, category, warehouse, supplier, sales, purchases, expenses and summary-report routes are present. Endpoint coverage and runtime tests remain incomplete. |
| PostgreSQL schema | IN PROGRESS | V1–V3 migration files exist. Startup currently applies pending migrations automatically; production rollout must use a deliberate backup/restore and migration procedure. |
| First owner provisioning | IMPLEMENTED IN CODE | One-time bootstrap token, password hashing and owner session creation exist. Must be tested against a disposable PostgreSQL instance. |
| Authentication | IN PROGRESS | JWT + server-side session check and login throttling exist. Password reset, session/device administration and full security tests remain. |
| Authorization/RBAC | IN PROGRESS | Permission catalog and role checks exist for several routes. Audit every endpoint and protect owner/admin escalation and self-lockout cases. |
| Store identity setup | IN PROGRESS | Store name and three HEX colors are saved centrally. Store image upload/crop, complete identity retrieval and cross-device live refresh are not complete. |
| Product/category CRUD | IN PROGRESS | Create and read flows exist. Update, archive, barcode/image management, search/filter/pagination and complete category lifecycle remain. |
| Inventory engine | IN PROGRESS | Stock and movement schema/read routes exist. Full audited adjustments, transfers, stocktakes and concurrency/idempotency tests remain. |
| Sales/POS | IN PROGRESS | Multi-item POS and server sale processing exist. Returns, complete order lifecycle, payment proofs and shipping remain. |
| Purchases/suppliers | IN PROGRESS | Multi-item purchase receiving and supplier endpoints exist. Full supplier statement/return workflows remain. |
| Accounting | IN PROGRESS | Expense posting and sales/purchase ledger integration are represented in current source history. Full account management, reconciliations, statements and audit verification remain. |
| Excel/CSV/PDF | NOT STARTED | No complete importer/exporter or report document pipeline verified. |
| Room cache | IN PROGRESS | Generic resource cache database exists. It is not yet integrated as a consistent offline repository for all screens. |
| WebSocket notifications | NOT STARTED | Not implemented in the inspected application source. |
| Backup/restore | IN PROGRESS | Scripts exist in the repository. Restore must be tested on disposable data and documented with verified output. |
| LAN HTTPS | BLOCKED | Private CA/server certificate provisioning and trust installation have not been tested on real Android devices. |
| Real device / multi-device tests | BLOCKED | Requires a running local server, PostgreSQL host, LAN and physical devices. |

## Safety and release gates

- No Firebase dependency is part of the intended local-network architecture.
- Do not connect Android directly to PostgreSQL.
- Do not mark a requirement TESTED without a reproducible test and evidence.
- Do not deploy migrations to a store database without a verified backup and restore plan.
- Do not publish an APK as release-ready until the current source builds, the critical workflows pass, and LAN TLS is verified.
- Do not claim multi-device synchronization until server-side conflict, reconnect and duplicate-request tests pass.

## Immediate next engineering tasks

1. Add the Gradle Wrapper and verify the Android/Ktor build in CI.
2. Add automated PostgreSQL integration tests for owner provisioning, login/session revocation, RBAC, sales, purchases, inventory and balanced journal posting.
3. Audit all Ktor routes for permission enforcement, validation, idempotency and consistent error responses.
4. Complete store identity image upload and identity retrieval/synchronization.
5. Integrate Room cache into repositories with explicit stale/offline states.
6. Implement stock transfers, stocktakes, returns, payment proof review and shipping.
7. Implement Excel/CSV import/export and PDF reporting.
8. Implement WebSocket events and reconnect/polling fallback.
9. Execute backup/restore and real multi-device LAN acceptance tests.
