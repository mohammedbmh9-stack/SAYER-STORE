# SAYER STORE — Android Architecture Baseline

## Scope of this document

This baseline governs the Android client foundation. The current production direction for this rebuild is the local-network architecture on branch local-network-rebuild: Android talks to the Ktor API over trusted LAN HTTPS; PostgreSQL remains server-side. The preserved Supabase cloud project is legacy data and is not an application runtime dependency for this branch.

## Dependency direction

The Android code follows these boundaries:

1. presentation/** and feature UI packages render state and forward user intent. They must not own business rules or database/network calls.
2. domain/** contains business models, repository contracts and use cases. It must not depend on Android, Compose, Room, Ktor or PostgreSQL.
3. data/** implements domain repository contracts and owns DTOs, local cache, API clients and mapping.
4. core/** contains cross-feature infrastructure and design-system primitives. It must not depend on feature screens.
5. The Ktor server is the authority for authentication, authorization, validation, financial and stock transactions, audit logging and idempotency.

Dependency direction is presentation -> domain <- data, with presentation and data using core abstractions where appropriate. The server is an independent deployable application.

## Target package layout

- core/common: result and operation-state contracts, dispatchers and shared error types.
- core/designsystem/theme: brand palette, color schemes, typography, shapes and theme mode.
- core/designsystem/components: reusable cards, section headers, fields, buttons, loading and empty states.
- core/network: Ktor client, TLS trust configuration and API error mapping.
- core/database: Room database and cache primitives.
- core/preferences: DataStore-backed local preferences.
- domain/model: business entities and value objects.
- domain/repository: repository contracts.
- domain/usecase: business use cases.
- data/remote: API DTOs and remote data sources.
- data/local: Room entities and DAOs.
- data/repository: repository implementations and synchronization boundaries.
- presentation/<feature>: screen, ViewModel and UI state for each feature.
- services: connectivity, sync scheduling and local notifications.

Existing feature screens are preserved during this foundation pass. They will be extracted into feature ViewModels and repository-backed presentation modules as each business feature is completed; no business workflow is rewritten merely to satisfy folder naming.

## Design-system rules

- Arabic RTL is the default application layout direction.
- Store identity is represented by three validated HEX colors: primary, secondary and accent.
- The default palette retains the existing BMH blue/navy/orange values; the store's selected palette is passed into SayerTheme as a value object.
- Light, dark and system modes share the same three-color source palette and derive readable Material 3 roles.
- Text, shape, elevation and spacing values are centralized. Screen files must not invent unrelated global colors or corner radii.
- The current bundled font fallback is Android's Sans Serif with Arabic system fallback. A licensed Cairo or IBM Plex Sans Arabic font file must be added and tested before claiming that font requirement complete.
- Animations must respect reduced-motion/accessibility preferences and must not delay financial or stock actions.

## State and data rules

- New asynchronous feature state uses OperationState and StateFlow from a ViewModel.
- Composables receive immutable state and callbacks; they do not call repositories or APIs directly.
- Cached data must be labeled as cached/stale when the server cannot confirm freshness.
- Financial and stock writes are never marked successful before the Ktor server confirms them.
- Offline drafts are distinct from committed operations.
- Never put database credentials, bootstrap secrets or signing secrets in the APK.

## Explicit exclusions

- No Firebase SDK or Firebase service.
- No Supabase runtime client in the local-network branch.
- No direct Android-to-PostgreSQL connection.
- No website, browser administration panel or WebView.
- No migration, reset or deletion of the preserved cloud project as part of this Android foundation work.
