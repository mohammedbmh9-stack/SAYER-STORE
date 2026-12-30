# Phase 6 — Ledger Posting and Multi-item Workflows

## Added
- Multi-item sales basket with payment total validation.
- Customer link required for any outstanding/credit sale balance.
- Multi-item purchase basket and purchase history.
- Duplicate product lines are preserved in invoice items while stock movements are aggregated once per product and operation.
- Unit cost snapshot stored on sale items for later COGS posting.
- Sales post revenue, cash/bank/card/other settlement, customer receivables, COGS and inventory reduction in one server transaction.
- Purchases post inventory or non-stock expenses, payment settlement and supplier payable in one server transaction.
- Expense transactions post balanced debit/credit journal entries.
- Basic chart of accounts seeded idempotently.
- Sales, purchase, inventory and expense RPCs remain executable only by service_role.

## Verification
- Supabase migrations applied.
- SQL dry-run exercised sale, purchase receipt, inventory adjustment and expense RPCs inside a block that rolled back test inserts.
- Existing owner profile and default store configuration were checked.
- Android CI previously produced a successful debug APK; final CI after the latest changes must be checked separately.

## Remaining scope
- No configured sales tax; non-zero tax input is rejected intentionally.
- Returns, shipping workflows, customer/supplier statements, broader financial reports and editable store settings are not complete.
- The full offline-first data path is not yet connected across all screens.
- A real-device and multi-device acceptance test remains necessary.
