-- Make the public catalog view honor caller permissions and RLS.
create or replace view public.public_catalog
with (security_invoker = true)
as
select id, sku, name, description, unit_name, sale_price
from public.products
where is_active = true;

grant select (id, sku, name, description, unit_name, sale_price)
on public.products to anon, authenticated;

drop policy if exists "public read active catalog" on public.products;
create policy "public read active catalog" on public.products
for select to anon using (is_active = true);

grant select on public.public_catalog to anon, authenticated;
