-- Public read-only storefront catalog. Only customer-facing columns are exposed.
create or replace view public.public_catalog as
select id, sku, name, description, unit_name, sale_price
from public.products
where is_active = true;

grant select on public.public_catalog to anon, authenticated;
