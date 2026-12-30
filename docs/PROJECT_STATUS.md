# SAYER STORE Local — Project Status

| Area | State | Evidence / next work |
|---|---|---|
| New clean Android native project | IN PROGRESS | Kotlin/Compose build target added; run CI |
| Local Ktor service | IN PROGRESS | health, setup, login, basic read routes |
| PostgreSQL schema | IN PROGRESS | initial normalized schema created |
| First owner provisioning | IMPLEMENTED IN CODE | one-time bootstrap token, BCrypt |
| Authorization/RBAC | NOT STARTED | role model exists; enforce permission per endpoint |
| Product/category CRUD | NOT STARTED | schema and read routes only |
| Stock engine | NOT STARTED | schema only; transactional commands required |
| Orders/payments/shipping | NOT STARTED | schema only |
| Accounting/reporting | NOT STARTED | schema only; journal posting required |
| Excel/CSV | NOT STARTED | no importer/exporter yet |
| Room/WorkManager sync | NOT STARTED | dependencies/data layer to add |
| WebSocket notifications | NOT STARTED | not implemented |
| Backup/restore | IN PROGRESS | scripts exist; restore must be tested on disposable data |
| HTTPS LAN provisioning | BLOCKED | store server and private CA not available to test here |
| Real device / multi-device tests | BLOCKED | physical LAN/server/devices required |

Never mark a requirement TESTED without an actual automated or manual test and recorded evidence.
