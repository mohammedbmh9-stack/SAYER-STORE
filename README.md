# SAYER STORE — Local Network Edition

This is a clean Android-native + local-server codebase on branch `local-network-rebuild`. The earlier cloud-connected app remains on `main`.

## Required architecture
- Android: Kotlin + Jetpack Compose, Arabic RTL, YER.
- Store server: Kotlin + Ktor, running on a dedicated computer inside the shop LAN.
- Database: PostgreSQL 17. Android devices never connect directly to PostgreSQL.
- REST API over HTTPS. WebSocket event delivery and Room-backed offline cache are subsequent implementation tasks.
- No Firebase, no Supabase runtime, no web dashboard and no WebView.

## Implemented in this foundation
- Native Android project and premium light/dark soft-card theme.
- Server URL setup with HTTPS-only requirement.
- Health-check and setup-status requests.
- First-owner provisioning endpoint guarded by a one-time server bootstrap token.
- Password login with BCrypt hashes and an expiring JWT.
- Initial PostgreSQL schema for store/users/roles/catalog/warehouses/stock/transfers/stocktakes/customers/orders/payment wallets/shipping/accounting/audit/idempotency/backup records.
- Read APIs for dashboard summary, products, categories, warehouses and customers.
- Docker Compose PostgreSQL + Ktor server layout.
- Backup and restore scripts with checksum verification.
- GitHub Actions builds Android APK and Ktor backend independently.

## Server deployment boundary
An Android APK alone cannot provide the shared multi-device central database. A dedicated Linux Mini PC or server is required. Install Docker Engine and Compose there, copy `.env.example` to `.env`, generate long random secrets, then run `docker compose up -d --build`. The compose file intentionally binds API port 8080 to loopback only. Add a TLS reverse proxy with a trusted private CA before enabling Android LAN connectivity. Do not expose PostgreSQL or the plain API port directly to the LAN or internet.

## Build
```bash
gradle --no-daemon :app:assembleDebug
gradle --no-daemon :server:build
```

## Current status
This is the initial clean foundation, not a finished commercial system. Product CRUD, sales, reservations, purchasing, adjustments/transfers/stocktake posting, payments review, delivery workflow, Excel import/export, complete double-entry accounting/reporting, customer/guest storefront, RBAC enforcement on every route, Room sync, WebSocket, file upload/storage, TLS provisioning, backup automation/restore testing and multi-device acceptance tests remain to be implemented and verified. The current dashboard explicitly avoids pretending these workflows are active.
