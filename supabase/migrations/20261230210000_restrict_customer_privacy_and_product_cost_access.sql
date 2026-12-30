-- Restrict customer privacy and expose employee-only product cost data through a role-checked view.
-- The public catalog remains limited to sale-facing fields and active products.

-- Customers must never access the full customer directory.
drop policy if exists "authorized read customers" on public.customers;
drop policy if exists "customer reads own customer record" on public.customers;
create policy "staff and customer own read customers" on public.customers
for select to authenticated
using (
  (select private.current_user_role()) in ('owner', 'manager', 'salesperson')
  or auth_user_id = (select auth.uid())
);

-- Employees may read the full catalog; customers may read active catalog rows only.
drop policy if exists "authenticated read products" on public.products;
drop policy if exists "customer reads active catalog" on public.products;
create policy "staff reads all products" on public.products
for select to authenticated
using (
  (select private.current_user_role()) in
    ('owner', 'manager', 'accountant', 'warehouse_keeper', 'salesperson')
);
create policy "customer reads active products" on public.products
for select to authenticated
using (
  is_active = true
  and (select private.current_user_role()) = 'customer'
);

-- A security-barrier view exposes cost/inventory configuration only to active staff roles.
create or replace view public.staff_products
with (security_barrier = true)
as
select p.id, p.sku, p.barcode, p.name, p.description, p.category_id,
       p.unit_name, p.cost_price, p.sale_price, p.min_stock, p.track_stock,
       p.is_active, p.created_at, p.updated_at
from public.products p
where (select private.current_user_role()) in
  ('owner', 'manager', 'accountant', 'warehouse_keeper', 'salesperson');

grant select on public.staff_products to authenticated;

-- Limit direct product-table reads to customer-facing columns.
-- Staff use staff_products for full reads; writes retain their existing RLS policies.
revoke select on table public.products from anon, authenticated;
revoke select (id, sku, barcode, name, description, category_id, unit_name,
               cost_price, sale_price, min_stock, track_stock, is_active,
               created_at, updated_at)
on table public.products from anon, authenticated;
grant select (id, sku, name, description, unit_name, sale_price, is_active)
on table public.products to anon, authenticated;

-- Customer-facing categories are active-only; all staff can read the full taxonomy.
drop policy if exists "authenticated read categories" on public.categories;
drop policy if exists "customer reads active categories" on public.categories;
create policy "staff and customers read categories" on public.categories
for select to authenticated
using (
  (select private.current_user_role()) in
    ('owner', 'manager', 'accountant', 'warehouse_keeper', 'salesperson')
  or (
    is_active = true
    and (select private.current_user_role()) = 'customer'
  )
);

-- Anonymous users have no reason to access these base tables directly.
revoke all privileges on table public.customers from anon;
revoke all privileges on table public.categories from anon;
revoke insert, update, delete, truncate, references, trigger
on table public.products from anon;
