-- RLS hardening and FK indexes (applied as harden_rls_and_add_fk_indexes)
create schema if not exists private;
revoke all on schema private from public,anon,authenticated;
create or replace function private.current_user_role()
returns text language sql stable security definer set search_path=''
as $$
 select p.role_code from public.profiles p
 where p.id=(select auth.uid()) and p.is_active=true limit 1;
$$;
revoke all on function private.current_user_role() from public,anon;
grant usage on schema private to authenticated;
grant execute on function private.current_user_role() to authenticated;
create or replace function public.current_user_role()
returns text language sql stable security invoker set search_path=''
as $$ select private.current_user_role(); $$;
create or replace function public.has_any_role(allowed_roles text[])
returns boolean language sql stable security invoker set search_path=''
as $$ select coalesce((select private.current_user_role())=any(allowed_roles),false); $$;

drop policy if exists "managers read profiles" on public.profiles;
drop policy if exists "managers update profiles" on public.profiles;
drop policy if exists "read own profile" on public.profiles;
create policy "read own profile or manager view" on public.profiles
for select to authenticated using(id=(select auth.uid()) or (select private.current_user_role()) in ('owner','manager'));
create policy "update own basic profile" on public.profiles
for update to authenticated using(id=(select auth.uid())) with check(id=(select auth.uid()));
revoke update on public.profiles from authenticated;
grant update(full_name,phone) on public.profiles to authenticated;

drop policy if exists "managers manage employees" on public.employees;
create policy "managers insert employees" on public.employees for insert to authenticated with check((select public.has_any_role(array['owner','manager'])));
create policy "managers update employees" on public.employees for update to authenticated using((select public.has_any_role(array['owner','manager']))) with check((select public.has_any_role(array['owner','manager'])));
create policy "managers delete employees" on public.employees for delete to authenticated using((select public.has_any_role(array['owner','manager'])));

drop policy if exists "authorized manage categories" on public.categories;
create policy "authorized insert categories" on public.categories for insert to authenticated with check((select public.has_any_role(array['owner','manager','warehouse_keeper'])));
create policy "authorized update categories" on public.categories for update to authenticated using((select public.has_any_role(array['owner','manager','warehouse_keeper']))) with check((select public.has_any_role(array['owner','manager','warehouse_keeper'])));
create policy "authorized delete categories" on public.categories for delete to authenticated using((select public.has_any_role(array['owner','manager','warehouse_keeper'])));

drop policy if exists "authorized manage products" on public.products;
create policy "authorized insert products" on public.products for insert to authenticated with check((select public.has_any_role(array['owner','manager','warehouse_keeper'])));
create policy "authorized update products" on public.products for update to authenticated using((select public.has_any_role(array['owner','manager','warehouse_keeper']))) with check((select public.has_any_role(array['owner','manager','warehouse_keeper'])));
create policy "authorized delete products" on public.products for delete to authenticated using((select public.has_any_role(array['owner','manager','warehouse_keeper'])));

drop policy if exists "managers manage warehouses" on public.warehouses;
create policy "managers insert warehouses" on public.warehouses for insert to authenticated with check((select public.has_any_role(array['owner','manager'])));
create policy "managers update warehouses" on public.warehouses for update to authenticated using((select public.has_any_role(array['owner','manager']))) with check((select public.has_any_role(array['owner','manager'])));
create policy "managers delete warehouses" on public.warehouses for delete to authenticated using((select public.has_any_role(array['owner','manager'])));

drop policy if exists "sales roles manage customers" on public.customers;
create policy "sales roles insert customers" on public.customers for insert to authenticated with check((select public.has_any_role(array['owner','manager','salesperson'])));
create policy "sales roles update customers" on public.customers for update to authenticated using((select public.has_any_role(array['owner','manager','salesperson']))) with check((select public.has_any_role(array['owner','manager','salesperson'])));
create policy "sales roles delete customers" on public.customers for delete to authenticated using((select public.has_any_role(array['owner','manager','salesperson'])));

drop policy if exists "authorized manage suppliers" on public.suppliers;
create policy "authorized insert suppliers" on public.suppliers for insert to authenticated with check((select public.has_any_role(array['owner','manager','accountant','warehouse_keeper'])));
create policy "authorized update suppliers" on public.suppliers for update to authenticated using((select public.has_any_role(array['owner','manager','accountant','warehouse_keeper']))) with check((select public.has_any_role(array['owner','manager','accountant','warehouse_keeper'])));
create policy "authorized delete suppliers" on public.suppliers for delete to authenticated using((select public.has_any_role(array['owner','manager','accountant','warehouse_keeper'])));

drop policy if exists "authorized manage expenses" on public.expenses;
create policy "authorized insert expenses" on public.expenses for insert to authenticated with check((select public.has_any_role(array['owner','manager','accountant'])));
create policy "authorized update expenses" on public.expenses for update to authenticated using((select public.has_any_role(array['owner','manager','accountant']))) with check((select public.has_any_role(array['owner','manager','accountant'])));
create policy "authorized delete expenses" on public.expenses for delete to authenticated using((select public.has_any_role(array['owner','manager','accountant'])));

create index if not exists profiles_role_code_idx on public.profiles(role_code);
create index if not exists employees_profile_id_idx on public.employees(profile_id);
create index if not exists role_permissions_permission_code_idx on public.role_permissions(permission_code);
create index if not exists warehouse_stock_product_id_idx on public.warehouse_stock(product_id);
create index if not exists sales_warehouse_id_idx on public.sales(warehouse_id);
create index if not exists sales_created_by_idx on public.sales(created_by);
create index if not exists sale_items_sale_id_idx on public.sale_items(sale_id);
create index if not exists sale_items_product_id_idx on public.sale_items(product_id);
create index if not exists payments_customer_id_idx on public.payments(customer_id);
create index if not exists payments_sale_id_idx on public.payments(sale_id);
create index if not exists payments_received_by_idx on public.payments(received_by);
create index if not exists accounts_parent_id_idx on public.accounts(parent_id);
create index if not exists journal_entries_created_by_idx on public.journal_entries(created_by);
create index if not exists journal_lines_entry_id_idx on public.journal_lines(journal_entry_id);
create index if not exists journal_lines_account_id_idx on public.journal_lines(account_id);
create index if not exists expenses_account_id_idx on public.expenses(account_id);
create index if not exists expenses_created_by_idx on public.expenses(created_by);
create index if not exists audit_logs_actor_id_idx on public.audit_logs(actor_id);
