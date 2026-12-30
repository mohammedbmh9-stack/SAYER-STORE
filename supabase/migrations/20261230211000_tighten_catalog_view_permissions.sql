-- Keep a single authenticated SELECT policy per catalog table and lock down view ACLs.

drop policy if exists "staff reads all products" on public.products;
drop policy if exists "customer reads active products" on public.products;
create policy "staff and customers read catalog products" on public.products
for select to authenticated
using (
  (select private.current_user_role()) in
    ('owner', 'manager', 'accountant', 'warehouse_keeper', 'salesperson')
  or (
    is_active = true
    and (select private.current_user_role()) = 'customer'
  )
);

-- Supabase default privileges can grant broad view ACLs; expose only SELECT intentionally.
revoke all privileges on table public.staff_products from anon, authenticated;
grant select on table public.staff_products to authenticated;

revoke all privileges on table public.public_catalog from anon, authenticated;
grant select on table public.public_catalog to anon, authenticated;
