-- Staff catalog reads now go through the role-checked store-operations Edge Function.
-- Public/customer catalog remains available through public_catalog.
drop view if exists public.staff_products;
