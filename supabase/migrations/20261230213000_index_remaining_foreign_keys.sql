-- Cover foreign keys that were reported as unindexed by the Supabase advisor.
-- These are additive, non-unique indexes and preserve all existing records.
create index if not exists operation_idempotency_actor_id_idx
  on public.operation_idempotency (actor_id);
create index if not exists purchase_items_product_id_idx
  on public.purchase_items (product_id);
create index if not exists purchases_accounting_entry_id_idx
  on public.purchases (accounting_entry_id);
create index if not exists purchases_created_by_idx
  on public.purchases (created_by);
create index if not exists purchases_supplier_id_idx
  on public.purchases (supplier_id);
create index if not exists purchases_warehouse_id_idx
  on public.purchases (warehouse_id);
create index if not exists sales_accounting_entry_id_idx
  on public.sales (accounting_entry_id);
create index if not exists stock_movements_created_by_idx
  on public.stock_movements (created_by);
create index if not exists supplier_payments_paid_by_idx
  on public.supplier_payments (paid_by);
create index if not exists supplier_payments_purchase_id_idx
  on public.supplier_payments (purchase_id);
create index if not exists supplier_payments_supplier_id_idx
  on public.supplier_payments (supplier_id);
