-- Create a usable default warehouse only when the store has no default warehouse.
insert into public.warehouses(name, location_description, is_default, is_active)
select 'المستودع الرئيسي', 'المستودع الافتراضي للمتجر', true, true
where not exists (
  select 1 from public.warehouses where is_default = true
);
