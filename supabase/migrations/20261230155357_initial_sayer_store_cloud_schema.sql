-- SAYER STORE initial cloud schema (applied to Supabase as initial_sayer_store_cloud_schema)
create extension if not exists pgcrypto;

create table public.store_settings (
 id smallint primary key default 1 check(id=1),
 store_name text not null default 'SAYER STORE',
 base_currency char(3) not null default 'YER' check(base_currency='YER'),
 timezone text not null default 'Asia/Aden', locale text not null default 'ar',
 created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create table public.roles(code text primary key, name_ar text not null, description text);
create table public.permissions(code text primary key, name_ar text not null, description text);
create table public.role_permissions(
 role_code text not null references public.roles(code) on delete cascade,
 permission_code text not null references public.permissions(code) on delete cascade,
 primary key(role_code,permission_code)
);
create table public.profiles(
 id uuid primary key references auth.users(id) on delete cascade,
 full_name text, phone text, role_code text not null default 'pending' references public.roles(code),
 is_active boolean not null default false, created_at timestamptz not null default now(),
 updated_at timestamptz not null default now()
);
create table public.employees(
 id uuid primary key default gen_random_uuid(), profile_id uuid unique references public.profiles(id) on delete set null,
 employee_number text unique, job_title text, hire_date date,
 salary_amount numeric(18,2) check(salary_amount is null or salary_amount>=0),
 notes text, is_active boolean not null default true,
 created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create table public.categories(
 id uuid primary key default gen_random_uuid(), name text not null,
 parent_id uuid references public.categories(id) on delete restrict, description text,
 is_active boolean not null default true, created_at timestamptz not null default now(),
 updated_at timestamptz not null default now(), unique(parent_id,name)
);
create table public.products(
 id uuid primary key default gen_random_uuid(), sku text unique, barcode text unique,
 name text not null, description text, category_id uuid references public.categories(id) on delete set null,
 unit_name text not null default 'قطعة', cost_price numeric(18,2) not null default 0 check(cost_price>=0),
 sale_price numeric(18,2) not null default 0 check(sale_price>=0),
 min_stock numeric(18,3) not null default 0 check(min_stock>=0),
 track_stock boolean not null default true, is_active boolean not null default true,
 created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create table public.warehouses(
 id uuid primary key default gen_random_uuid(), name text not null unique,
 location_description text, is_default boolean not null default false,
 is_active boolean not null default true, created_at timestamptz not null default now()
);
create unique index warehouses_one_default_idx on public.warehouses(is_default) where is_default;
create table public.warehouse_stock(
 warehouse_id uuid not null references public.warehouses(id) on delete restrict,
 product_id uuid not null references public.products(id) on delete restrict,
 quantity numeric(18,3) not null default 0, reserved_quantity numeric(18,3) not null default 0,
 updated_at timestamptz not null default now(), primary key(warehouse_id,product_id),
 check(quantity>=0 and reserved_quantity>=0 and reserved_quantity<=quantity)
);
create table public.customers(
 id uuid primary key default gen_random_uuid(), customer_number text unique, full_name text not null,
 phone text, email text, address text, notes text, opening_balance numeric(18,2) not null default 0,
 is_active boolean not null default true, created_at timestamptz not null default now(),
 updated_at timestamptz not null default now()
);
create table public.suppliers(
 id uuid primary key default gen_random_uuid(), supplier_number text unique, name text not null,
 phone text, email text, address text, notes text, opening_balance numeric(18,2) not null default 0,
 is_active boolean not null default true, created_at timestamptz not null default now(),
 updated_at timestamptz not null default now()
);
create table public.sales(
 id uuid primary key default gen_random_uuid(), invoice_number text unique,
 customer_id uuid references public.customers(id) on delete set null,
 warehouse_id uuid references public.warehouses(id) on delete restrict,
 created_by uuid references public.profiles(id) on delete set null,
 status text not null default 'draft' check(status in ('draft','pending_sync','confirmed','cancelled')),
 subtotal numeric(18,2) not null default 0 check(subtotal>=0),
 discount_amount numeric(18,2) not null default 0 check(discount_amount>=0),
 tax_amount numeric(18,2) not null default 0 check(tax_amount>=0),
 total_amount numeric(18,2) not null default 0 check(total_amount>=0),
 paid_amount numeric(18,2) not null default 0 check(paid_amount>=0),
 currency char(3) not null default 'YER' check(currency='YER'), notes text,
 created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create table public.sale_items(
 id uuid primary key default gen_random_uuid(), sale_id uuid not null references public.sales(id) on delete cascade,
 product_id uuid not null references public.products(id) on delete restrict,
 product_name_snapshot text not null, sku_snapshot text,
 quantity numeric(18,3) not null check(quantity>0),
 unit_price numeric(18,2) not null check(unit_price>=0),
 discount_amount numeric(18,2) not null default 0 check(discount_amount>=0),
 line_total numeric(18,2) not null check(line_total>=0)
);
create table public.payments(
 id uuid primary key default gen_random_uuid(), payment_number text unique,
 customer_id uuid references public.customers(id) on delete set null,
 sale_id uuid references public.sales(id) on delete set null,
 payment_method text not null check(payment_method in ('cash','bank_transfer','card','other')),
 amount numeric(18,2) not null check(amount>0),
 currency char(3) not null default 'YER' check(currency='YER'),
 reference_number text, received_by uuid references public.profiles(id) on delete set null,
 paid_at timestamptz not null default now(), notes text
);
create table public.accounts(
 id uuid primary key default gen_random_uuid(), code text not null unique, name_ar text not null,
 account_type text not null check(account_type in ('asset','liability','equity','revenue','expense')),
 parent_id uuid references public.accounts(id) on delete restrict,
 is_system boolean not null default false, is_active boolean not null default true,
 created_at timestamptz not null default now()
);
create table public.journal_entries(
 id uuid primary key default gen_random_uuid(), entry_number text unique,
 entry_date date not null default current_date, description text not null,
 source_type text, source_id uuid,
 status text not null default 'draft' check(status in ('draft','posted','reversed')),
 created_by uuid references public.profiles(id) on delete set null,
 posted_at timestamptz, created_at timestamptz not null default now()
);
create table public.journal_lines(
 id uuid primary key default gen_random_uuid(),
 journal_entry_id uuid not null references public.journal_entries(id) on delete restrict,
 account_id uuid not null references public.accounts(id) on delete restrict, description text,
 debit numeric(18,2) not null default 0 check(debit>=0),
 credit numeric(18,2) not null default 0 check(credit>=0),
 check((debit=0 and credit>0) or (credit=0 and debit>0))
);
create table public.expenses(
 id uuid primary key default gen_random_uuid(), expense_number text unique,
 account_id uuid references public.accounts(id) on delete restrict,
 description text not null, amount numeric(18,2) not null check(amount>0),
 currency char(3) not null default 'YER' check(currency='YER'),
 expense_date date not null default current_date, payment_method text not null default 'cash',
 created_by uuid references public.profiles(id) on delete set null,
 created_at timestamptz not null default now()
);
create table public.audit_logs(
 id bigint generated always as identity primary key,
 actor_id uuid references public.profiles(id) on delete set null,
 action text not null, table_name text not null, record_id text,
 old_data jsonb, new_data jsonb, created_at timestamptz not null default now()
);

create index products_category_idx on public.products(category_id);
create index products_name_idx on public.products using gin(to_tsvector('simple',name));
create index customers_phone_idx on public.customers(phone);
create index sales_created_at_idx on public.sales(created_at desc);
create index sales_customer_idx on public.sales(customer_id);
create index payments_paid_at_idx on public.payments(paid_at desc);
create index journal_entries_date_idx on public.journal_entries(entry_date desc);
create index audit_logs_created_at_idx on public.audit_logs(created_at desc);

insert into public.roles(code,name_ar,description) values
 ('owner','مالك المتجر','صلاحيات كاملة'),('manager','مدير','إدارة التشغيل والموظفين'),
 ('accountant','محاسب','الحسابات والتقارير المالية'),('warehouse_keeper','أمين مخزن','المنتجات والمخزون'),
 ('salesperson','بائع','العملاء والمبيعات'),('pending','بانتظار التفعيل','حساب جديد لم يمنح صلاحيات بعد')
on conflict(code) do nothing;
insert into public.permissions(code,name_ar) values
 ('store.manage','إدارة إعدادات المتجر'),('employees.manage','إدارة الموظفين والصلاحيات'),
 ('catalog.manage','إدارة المنتجات والتصنيفات'),('inventory.manage','إدارة المخزون'),
 ('sales.manage','إدارة المبيعات'),('customers.manage','إدارة العملاء'),
 ('purchases.manage','إدارة المشتريات والموردين'),('accounting.manage','إدارة الحسابات'),
 ('reports.view','عرض التقارير'),('audit.view','عرض سجل التدقيق')
on conflict(code) do nothing;
insert into public.role_permissions(role_code,permission_code)
select 'owner',code from public.permissions on conflict do nothing;
insert into public.role_permissions(role_code,permission_code) values
 ('manager','employees.manage'),('manager','catalog.manage'),('manager','inventory.manage'),
 ('manager','sales.manage'),('manager','customers.manage'),('manager','purchases.manage'),('manager','reports.view'),
 ('accountant','accounting.manage'),('accountant','reports.view'),
 ('warehouse_keeper','catalog.manage'),('warehouse_keeper','inventory.manage'),
 ('salesperson','sales.manage'),('salesperson','customers.manage')
on conflict do nothing;
insert into public.store_settings(id) values(1) on conflict(id) do nothing;

create or replace function public.handle_new_auth_user()
returns trigger language plpgsql security invoker set search_path=''
as $$
begin
 insert into public.profiles(id,full_name,role_code,is_active)
 values(new.id,coalesce(new.raw_user_meta_data->>'full_name',''),'pending',false);
 return new;
end;
$$;
drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created after insert on auth.users
for each row execute procedure public.handle_new_auth_user();

create or replace function public.current_user_role()
returns text language sql stable security invoker set search_path=''
as $$
 select p.role_code from public.profiles p
 where p.id=(select auth.uid()) and p.is_active=true limit 1;
$$;
create or replace function public.has_any_role(allowed_roles text[])
returns boolean language sql stable security invoker set search_path=''
as $$
 select coalesce((select public.current_user_role())=any(allowed_roles),false);
$$;

alter table public.store_settings enable row level security;
alter table public.roles enable row level security;
alter table public.permissions enable row level security;
alter table public.role_permissions enable row level security;
alter table public.profiles enable row level security;
alter table public.employees enable row level security;
alter table public.categories enable row level security;
alter table public.products enable row level security;
alter table public.warehouses enable row level security;
alter table public.warehouse_stock enable row level security;
alter table public.customers enable row level security;
alter table public.suppliers enable row level security;
alter table public.sales enable row level security;
alter table public.sale_items enable row level security;
alter table public.payments enable row level security;
alter table public.accounts enable row level security;
alter table public.journal_entries enable row level security;
alter table public.journal_lines enable row level security;
alter table public.expenses enable row level security;
alter table public.audit_logs enable row level security;

create policy "authenticated read store settings" on public.store_settings for select to authenticated using((select public.current_user_role()) is not null);
create policy "owner manager update store settings" on public.store_settings for update to authenticated using((select public.has_any_role(array['owner','manager']))) with check((select public.has_any_role(array['owner','manager'])));
create policy "authenticated read roles" on public.roles for select to authenticated using((select public.current_user_role()) is not null);
create policy "authenticated read permissions" on public.permissions for select to authenticated using((select public.current_user_role()) is not null);
create policy "authenticated read role permissions" on public.role_permissions for select to authenticated using((select public.current_user_role()) is not null);
create policy "read own profile" on public.profiles for select to authenticated using(id=(select auth.uid()));
create policy "managers read profiles" on public.profiles for select to authenticated using((select public.has_any_role(array['owner','manager'])));
create policy "managers update profiles" on public.profiles for update to authenticated using((select public.has_any_role(array['owner','manager']))) with check((select public.has_any_role(array['owner','manager'])));
create policy "managers manage employees" on public.employees for all to authenticated using((select public.has_any_role(array['owner','manager']))) with check((select public.has_any_role(array['owner','manager'])));
create policy "employees read own employee record" on public.employees for select to authenticated using(profile_id=(select auth.uid()));
create policy "authenticated read categories" on public.categories for select to authenticated using((select public.current_user_role()) is not null);
create policy "authorized manage categories" on public.categories for all to authenticated using((select public.has_any_role(array['owner','manager','warehouse_keeper']))) with check((select public.has_any_role(array['owner','manager','warehouse_keeper'])));
create policy "authenticated read products" on public.products for select to authenticated using((select public.current_user_role()) is not null);
create policy "authorized manage products" on public.products for all to authenticated using((select public.has_any_role(array['owner','manager','warehouse_keeper']))) with check((select public.has_any_role(array['owner','manager','warehouse_keeper'])));
create policy "authenticated read warehouses" on public.warehouses for select to authenticated using((select public.current_user_role()) is not null);
create policy "managers manage warehouses" on public.warehouses for all to authenticated using((select public.has_any_role(array['owner','manager']))) with check((select public.has_any_role(array['owner','manager'])));
create policy "authenticated read stock" on public.warehouse_stock for select to authenticated using((select public.current_user_role()) is not null);
create policy "authorized read customers" on public.customers for select to authenticated using((select public.current_user_role()) is not null);
create policy "sales roles manage customers" on public.customers for all to authenticated using((select public.has_any_role(array['owner','manager','salesperson']))) with check((select public.has_any_role(array['owner','manager','salesperson'])));
create policy "authorized read suppliers" on public.suppliers for select to authenticated using((select public.has_any_role(array['owner','manager','accountant','warehouse_keeper'])));
create policy "authorized manage suppliers" on public.suppliers for all to authenticated using((select public.has_any_role(array['owner','manager','accountant','warehouse_keeper']))) with check((select public.has_any_role(array['owner','manager','accountant','warehouse_keeper'])));
create policy "authorized read sales" on public.sales for select to authenticated using((select public.has_any_role(array['owner','manager','accountant','salesperson'])));
create policy "authorized read sale items" on public.sale_items for select to authenticated using((select public.has_any_role(array['owner','manager','accountant','salesperson'])));
create policy "authorized read payments" on public.payments for select to authenticated using((select public.has_any_role(array['owner','manager','accountant'])));
create policy "authorized read accounts" on public.accounts for select to authenticated using((select public.has_any_role(array['owner','manager','accountant'])));
create policy "authorized read journal entries" on public.journal_entries for select to authenticated using((select public.has_any_role(array['owner','manager','accountant'])));
create policy "authorized read journal lines" on public.journal_lines for select to authenticated using((select public.has_any_role(array['owner','manager','accountant'])));
create policy "authorized manage expenses" on public.expenses for all to authenticated using((select public.has_any_role(array['owner','manager','accountant']))) with check((select public.has_any_role(array['owner','manager','accountant'])));
create policy "owner manager read audit logs" on public.audit_logs for select to authenticated using((select public.has_any_role(array['owner','manager'])));

do $$
begin
 if exists(select 1 from pg_publication where pubname='supabase_realtime') then
  alter publication supabase_realtime add table public.products;
  alter publication supabase_realtime add table public.warehouse_stock;
  alter publication supabase_realtime add table public.sales;
 end if;
exception when duplicate_object then null;
end $$;
