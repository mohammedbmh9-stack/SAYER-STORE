# Phase 4 — Arabic Store Workspace

## Included
- RTL Compose sign-in flow using Supabase Auth.
- Active employee profile check before opening the store.
- Dashboard for product, customer and invoice counts.
- Navigation for products, warehouse stock, sales, customers and purchasing.
- Product and customer listing/creation via PostgREST under existing RLS policies.
- Employee management entry for owner and manager roles.
- Sales creation form calling the protected `store-operations` Edge Function.
- Inventory adjustment form for owner, manager and warehouse keeper.
- Purchase receiving form and supplier creation.
- A default warehouse is seeded only if no default warehouse existed.

## Boundaries
- Sales forms currently support one product line per submission.
- Purchase receiving currently supports one product line per submission.
- Sales and purchases rely on the server-side transaction RPCs; no financial or stock writes are performed directly from the Android client.
- There is no full accounting posting pipeline yet.
- No real-device acceptance test has been completed.
