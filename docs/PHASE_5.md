# Phase 5 — Local Storage and Synchronization Foundation

## Included
- Room database with product cache, customer cache and pending operation outbox.
- DAO interfaces for cache reads/writes and durable pending-operation management.
- Unique idempotency keys per pending operation.
- WorkManager periodic worker, requiring network connectivity.
- Scheduler is started from Android application activity startup.
- Worker uses the authenticated Supabase session and retries failed work.

## Current limits
- Product and customer caches are not yet the primary read path for every screen.
- Existing screens have not all been connected to enqueue offline mutations.
- The worker currently supports only a limited set of table inserts and the store-operations route.
- Do not represent offline sales as confirmed until the server accepts the transaction.
- A later phase must define conflict resolution, retry visibility and device-level sync status.
