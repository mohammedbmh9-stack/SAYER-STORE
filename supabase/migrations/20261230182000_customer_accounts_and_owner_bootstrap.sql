-- Customer self-service identity and one-time first-owner bootstrap.
-- Safe additive migration: preserves all existing accounts and business data.
insert into public.roles(code,name_ar,description)
values ('customer','عميل','حساب عميل للتصفح ومتابعة المشتريات')
on conflict (code) do nothing;

alter table public.customers
  add column if not exists auth_user_id uuid references auth.users(id) on delete set null;

create unique index if not exists customers_auth_user_id_uidx
  on public.customers(auth_user_id) where auth_user_id is not null;

drop policy if exists "customer reads own customer record" on public.customers;
create policy "customer reads own customer record" on public.customers
for select to authenticated
using (auth_user_id = (select auth.uid()));

drop policy if exists "customer reads active catalog" on public.products;
create policy "customer reads active catalog" on public.products
for select to authenticated
using (is_active = true and (select private.current_user_role()) = 'customer');

drop policy if exists "customer reads active categories" on public.categories;
create policy "customer reads active categories" on public.categories
for select to authenticated
using (is_active = true and (select private.current_user_role()) = 'customer');

create or replace function public.register_customer_account(
  p_full_name text,
  p_phone text default null
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_user_id uuid := auth.uid();
  v_customer_id uuid;
  v_name text := btrim(coalesce(p_full_name, ''));
  v_phone text := nullif(btrim(coalesce(p_phone, '')), '');
begin
  if v_user_id is null then
    raise exception 'Authentication required';
  end if;
  if length(v_name) < 2 or length(v_name) > 160 then
    raise exception 'A valid full name is required';
  end if;
  if v_phone is not null and length(v_phone) > 40 then
    raise exception 'Phone number is too long';
  end if;

  perform pg_advisory_xact_lock(hashtext('sayer-store-customer-registration'));
  if exists (
    select 1 from public.profiles
    where id = v_user_id and role_code not in ('pending','customer')
  ) then
    raise exception 'This account is already assigned to a staff role';
  end if;

  update public.profiles
  set full_name = v_name, phone = v_phone, role_code = 'customer',
      is_active = true, updated_at = now()
  where id = v_user_id;

  if not found then
    raise exception 'Profile was not created';
  end if;

  insert into public.customers(auth_user_id, full_name, phone, is_active)
  values (v_user_id, v_name, v_phone, true)
  on conflict (auth_user_id) where auth_user_id is not null
  do update set full_name = excluded.full_name, phone = excluded.phone,
                is_active = true, updated_at = now()
  returning id into v_customer_id;

  return v_customer_id;
end;
$$;

create or replace function public.claim_first_store_owner(p_full_name text)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_user_id uuid := auth.uid();
  v_name text := btrim(coalesce(p_full_name, ''));
begin
  if v_user_id is null then
    raise exception 'Authentication required';
  end if;
  if length(v_name) < 2 or length(v_name) > 160 then
    raise exception 'A valid owner name is required';
  end if;

  perform pg_advisory_xact_lock(hashtext('sayer-store-first-owner'));
  if exists (select 1 from public.profiles where role_code = 'owner') then
    raise exception 'Store owner is already configured';
  end if;

  update public.profiles
  set full_name = v_name, role_code = 'owner', is_active = true, updated_at = now()
  where id = v_user_id and role_code = 'pending';
  if not found then
    raise exception 'Only a new pending account can claim first-owner access';
  end if;

  insert into public.employees(profile_id, job_title, is_active)
  values (v_user_id, 'مالك المتجر', true)
  on conflict (profile_id) do update set job_title = excluded.job_title, is_active = true;

  insert into public.audit_logs(actor_id, action, table_name, record_id, new_data)
  values (v_user_id, 'store.owner.bootstrap', 'profiles', v_user_id::text,
          jsonb_build_object('role_code','owner'));
  return true;
end;
$$;

revoke all on function public.register_customer_account(text,text) from public, anon;
grant execute on function public.register_customer_account(text,text) to authenticated;
revoke all on function public.claim_first_store_owner(text) from public, anon;
grant execute on function public.claim_first_store_owner(text) to authenticated;
