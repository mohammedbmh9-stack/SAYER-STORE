-- Secure transactional store operations.
-- All writes to financial and stock records are performed by service-role RPCs
-- invoked only after the Edge Function validates the user's JWT and role.

create table if not exists public.operation_idempotency (
  idempotency_key text primary key,
  operation_type text not null,
  actor_id uuid not null references public.profiles(id) on delete restrict,
  response_json jsonb,
  created_at timestamptz not null default now()
);

alter table public.sales
  add column if not exists idempotency_key text;
create unique index if not exists sales_idempotency_key_uidx
  on public.sales(idempotency_key)
  where idempotency_key is not null;

create table if not exists public.stock_movements (
  id uuid primary key default gen_random_uuid(),
  warehouse_id uuid not null references public.warehouses(id) on delete restrict,
  product_id uuid not null references public.products(id) on delete restrict,
  movement_type text not null check (movement_type in ('sale','purchase','adjustment','return')),
  quantity_delta numeric(18,3) not null check (quantity_delta <> 0),
  reference_type text,
  reference_id uuid,
  idempotency_key text,
  notes text,
  created_by uuid references public.profiles(id) on delete set null,
  created_at timestamptz not null default now()
);
create index if not exists stock_movements_product_date_idx
  on public.stock_movements(product_id, created_at desc);
create index if not exists stock_movements_warehouse_date_idx
  on public.stock_movements(warehouse_id, created_at desc);
create unique index if not exists stock_movements_idempotency_uidx
  on public.stock_movements(idempotency_key)
  where idempotency_key is not null;

create table if not exists public.purchases (
  id uuid primary key default gen_random_uuid(),
  purchase_number text unique,
  supplier_id uuid not null references public.suppliers(id) on delete restrict,
  warehouse_id uuid not null references public.warehouses(id) on delete restrict,
  created_by uuid references public.profiles(id) on delete set null,
  status text not null default 'received' check (status in ('draft','received','cancelled')),
  subtotal numeric(18,2) not null default 0 check (subtotal >= 0),
  discount_amount numeric(18,2) not null default 0 check (discount_amount >= 0),
  tax_amount numeric(18,2) not null default 0 check (tax_amount >= 0),
  total_amount numeric(18,2) not null default 0 check (total_amount >= 0),
  paid_amount numeric(18,2) not null default 0 check (paid_amount >= 0),
  currency char(3) not null default 'YER' check (currency = 'YER'),
  notes text,
  idempotency_key text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create unique index if not exists purchases_idempotency_key_uidx
  on public.purchases(idempotency_key) where idempotency_key is not null;
create index if not exists purchases_created_at_idx
  on public.purchases(created_at desc);

create table if not exists public.purchase_items (
  id uuid primary key default gen_random_uuid(),
  purchase_id uuid not null references public.purchases(id) on delete cascade,
  product_id uuid not null references public.products(id) on delete restrict,
  product_name_snapshot text not null,
  sku_snapshot text,
  quantity numeric(18,3) not null check (quantity > 0),
  unit_cost numeric(18,2) not null check (unit_cost >= 0),
  discount_amount numeric(18,2) not null default 0 check (discount_amount >= 0),
  line_total numeric(18,2) not null check (line_total >= 0)
);
create index if not exists purchase_items_purchase_idx on public.purchase_items(purchase_id);

create table if not exists public.supplier_payments (
  id uuid primary key default gen_random_uuid(),
  payment_number text unique,
  supplier_id uuid not null references public.suppliers(id) on delete restrict,
  purchase_id uuid references public.purchases(id) on delete set null,
  payment_method text not null check (payment_method in ('cash','bank_transfer','card','other')),
  amount numeric(18,2) not null check (amount > 0),
  currency char(3) not null default 'YER' check (currency = 'YER'),
  reference_number text,
  paid_by uuid references public.profiles(id) on delete set null,
  paid_at timestamptz not null default now(),
  notes text,
  idempotency_key text unique
);
create index if not exists supplier_payments_date_idx
  on public.supplier_payments(paid_at desc);

alter table public.operation_idempotency enable row level security;
alter table public.stock_movements enable row level security;
alter table public.purchases enable row level security;
alter table public.purchase_items enable row level security;
alter table public.supplier_payments enable row level security;

revoke all on public.operation_idempotency from anon, authenticated;
revoke all on public.stock_movements from anon, authenticated;
revoke all on public.purchases from anon, authenticated;
revoke all on public.purchase_items from anon, authenticated;
revoke all on public.supplier_payments from anon, authenticated;
grant all on public.operation_idempotency to service_role;
grant all on public.stock_movements to service_role;
grant all on public.purchases to service_role;
grant all on public.purchase_items to service_role;
grant all on public.supplier_payments to service_role;
grant select on public.stock_movements, public.purchases, public.purchase_items, public.supplier_payments to authenticated;

drop policy if exists "authorized read stock movements" on public.stock_movements;
create policy "authorized read stock movements" on public.stock_movements
  for select to authenticated
  using ((select public.has_any_role(array['owner','manager','accountant','warehouse_keeper'])));
drop policy if exists "authorized read purchases" on public.purchases;
create policy "authorized read purchases" on public.purchases
  for select to authenticated
  using ((select public.has_any_role(array['owner','manager','accountant','warehouse_keeper'])));
drop policy if exists "authorized read purchase items" on public.purchase_items;
create policy "authorized read purchase items" on public.purchase_items
  for select to authenticated
  using ((select public.has_any_role(array['owner','manager','accountant','warehouse_keeper'])));
drop policy if exists "authorized read supplier payments" on public.supplier_payments;
create policy "authorized read supplier payments" on public.supplier_payments
  for select to authenticated
  using ((select public.has_any_role(array['owner','manager','accountant'])));

create or replace function public.create_sale_transaction(
  p_actor_id uuid,
  p_idempotency_key text,
  p_warehouse_id uuid,
  p_items jsonb,
  p_customer_id uuid default null,
  p_discount numeric default 0,
  p_tax numeric default 0,
  p_paid numeric default 0,
  p_payment_method text default null,
  p_notes text default null
) returns jsonb
language plpgsql
security invoker
set search_path = public, pg_temp
as $$
declare
  v_existing public.operation_idempotency%rowtype;
  v_sale_id uuid := gen_random_uuid();
  v_invoice text;
  v_subtotal numeric(18,2);
  v_total numeric(18,2);
  v_item record;
  v_product public.products%rowtype;
  v_stock public.warehouse_stock%rowtype;
  v_line_total numeric(18,2);
  v_result jsonb;
begin
  if p_actor_id is null or p_idempotency_key is null or length(p_idempotency_key) < 16 then
    raise exception 'invalid_actor_or_idempotency_key' using errcode='22023';
  end if;
  if jsonb_typeof(p_items) <> 'array' or jsonb_array_length(p_items) < 1 or jsonb_array_length(p_items) > 300 then
    raise exception 'invalid_sale_items' using errcode='22023';
  end if;
  if coalesce(p_discount,0) < 0 or coalesce(p_tax,0) < 0 or coalesce(p_paid,0) < 0 then
    raise exception 'invalid_sale_amounts' using errcode='22023';
  end if;
  if p_paid > 0 and p_payment_method not in ('cash','bank_transfer','card','other') then
    raise exception 'invalid_payment_method' using errcode='22023';
  end if;

  insert into public.operation_idempotency(idempotency_key,operation_type,actor_id)
  values(p_idempotency_key,'create_sale',p_actor_id)
  on conflict(idempotency_key) do nothing;
  select * into v_existing
  from public.operation_idempotency
  where idempotency_key=p_idempotency_key
  for update;
  if v_existing.operation_type <> 'create_sale' or v_existing.actor_id <> p_actor_id then
    raise exception 'idempotency_key_already_used' using errcode='23505';
  end if;
  if v_existing.response_json is not null then
    return v_existing.response_json;
  end if;

  if not exists(select 1 from public.warehouses where id=p_warehouse_id and is_active) then
    raise exception 'warehouse_not_found_or_inactive' using errcode='23503';
  end if;
  if p_customer_id is not null and not exists(select 1 from public.customers where id=p_customer_id and is_active) then
    raise exception 'customer_not_found_or_inactive' using errcode='23503';
  end if;
  if exists (
    select 1 from jsonb_to_recordset(p_items) as x(product_id uuid, quantity numeric, unit_price numeric, discount_amount numeric)
    where product_id is null or quantity is null or quantity <= 0
      or unit_price is null or unit_price < 0
      or coalesce(discount_amount,0) < 0
      or coalesce(discount_amount,0) > quantity * unit_price
  ) then
    raise exception 'invalid_sale_line' using errcode='22023';
  end if;

  select round(coalesce(sum(x.quantity*x.unit_price-coalesce(x.discount_amount,0)),0),2)
  into v_subtotal
  from jsonb_to_recordset(p_items) as x(product_id uuid, quantity numeric, unit_price numeric, discount_amount numeric);
  if v_subtotal <= 0 or p_discount > v_subtotal then
    raise exception 'invalid_sale_total' using errcode='22023';
  end if;
  v_total := round(v_subtotal - p_discount + p_tax,2);
  if p_paid > v_total then
    raise exception 'paid_amount_exceeds_total' using errcode='22023';
  end if;

  v_invoice := 'INV-' || to_char(now(),'YYYYMMDD') || '-' || upper(substr(replace(v_sale_id::text,'-',''),1,8));
  insert into public.sales(id,invoice_number,customer_id,warehouse_id,created_by,status,
    subtotal,discount_amount,tax_amount,total_amount,paid_amount,currency,notes,idempotency_key)
  values(v_sale_id,v_invoice,p_customer_id,p_warehouse_id,p_actor_id,'confirmed',
    v_subtotal,p_discount,p_tax,v_total,p_paid,'YER',p_notes,p_idempotency_key);

  for v_item in
    select * from jsonb_to_recordset(p_items) as x(product_id uuid, quantity numeric, unit_price numeric, discount_amount numeric)
    order by product_id
  loop
    select * into v_product from public.products
    where id=v_item.product_id and is_active
    for share;
    if not found then
      raise exception 'product_not_found_or_inactive' using errcode='23503';
    end if;

    v_line_total := round(v_item.quantity*v_item.unit_price-coalesce(v_item.discount_amount,0),2);
    insert into public.sale_items(sale_id,product_id,product_name_snapshot,sku_snapshot,
      quantity,unit_price,discount_amount,line_total)
    values(v_sale_id,v_product.id,v_product.name,v_product.sku,v_item.quantity,
      v_item.unit_price,coalesce(v_item.discount_amount,0),v_line_total);

    if v_product.track_stock then
      insert into public.warehouse_stock(warehouse_id,product_id,quantity,reserved_quantity)
      values(p_warehouse_id,v_product.id,0,0)
      on conflict(warehouse_id,product_id) do nothing;
      select * into v_stock from public.warehouse_stock
      where warehouse_id=p_warehouse_id and product_id=v_product.id
      for update;
      if v_stock.quantity-v_stock.reserved_quantity < v_item.quantity then
        raise exception 'insufficient_stock_for_product:%',v_product.name using errcode='P0001';
      end if;
      update public.warehouse_stock
      set quantity=quantity-v_item.quantity,updated_at=now()
      where warehouse_id=p_warehouse_id and product_id=v_product.id;
      insert into public.stock_movements(warehouse_id,product_id,movement_type,quantity_delta,
        reference_type,reference_id,idempotency_key,notes,created_by)
      values(p_warehouse_id,v_product.id,'sale',-v_item.quantity,'sales',v_sale_id,
        p_idempotency_key || ':' || v_product.id::text,p_notes,p_actor_id)
      on conflict(idempotency_key) do nothing;
    end if;
  end loop;

  if p_paid > 0 then
    insert into public.payments(payment_number,customer_id,sale_id,payment_method,
      amount,currency,received_by,notes)
    values('PAY-' || upper(substr(replace(gen_random_uuid()::text,'-',''),1,10)),
      p_customer_id,v_sale_id,p_payment_method,p_paid,'YER',p_actor_id,p_notes);
  end if;

  insert into public.audit_logs(actor_id,action,table_name,record_id,new_data)
  values(p_actor_id,'sale.create','sales',v_sale_id::text,
    jsonb_build_object('invoice_number',v_invoice,'total_amount',v_total,'paid_amount',p_paid));

  v_result := jsonb_build_object('ok',true,'sale_id',v_sale_id,'invoice_number',v_invoice,
    'subtotal',v_subtotal,'total_amount',v_total,'paid_amount',p_paid,'currency','YER');
  update public.operation_idempotency set response_json=v_result
  where idempotency_key=p_idempotency_key;
  return v_result;
end;
$$;

create or replace function public.adjust_inventory_transaction(
  p_actor_id uuid,
  p_idempotency_key text,
  p_warehouse_id uuid,
  p_product_id uuid,
  p_quantity_delta numeric,
  p_notes text
) returns jsonb
language plpgsql
security invoker
set search_path = public, pg_temp
as $$
declare
  v_existing public.operation_idempotency%rowtype;
  v_product public.products%rowtype;
  v_stock public.warehouse_stock%rowtype;
  v_new_qty numeric(18,3);
  v_result jsonb;
begin
  if p_actor_id is null or p_idempotency_key is null or length(p_idempotency_key)<16
    or p_quantity_delta is null or p_quantity_delta=0 or length(trim(coalesce(p_notes,'')))<3 then
    raise exception 'invalid_inventory_adjustment' using errcode='22023';
  end if;

  insert into public.operation_idempotency(idempotency_key,operation_type,actor_id)
  values(p_idempotency_key,'adjust_inventory',p_actor_id)
  on conflict(idempotency_key) do nothing;
  select * into v_existing from public.operation_idempotency
  where idempotency_key=p_idempotency_key for update;
  if v_existing.operation_type <> 'adjust_inventory' or v_existing.actor_id <> p_actor_id then
    raise exception 'idempotency_key_already_used' using errcode='23505';
  end if;
  if v_existing.response_json is not null then return v_existing.response_json; end if;

  select * into v_product from public.products where id=p_product_id and is_active for share;
  if not found then raise exception 'product_not_found_or_inactive' using errcode='23503'; end if;
  if not v_product.track_stock then raise exception 'product_does_not_track_stock' using errcode='22023'; end if;
  if not exists(select 1 from public.warehouses where id=p_warehouse_id and is_active) then
    raise exception 'warehouse_not_found_or_inactive' using errcode='23503';
  end if;

  insert into public.warehouse_stock(warehouse_id,product_id,quantity,reserved_quantity)
  values(p_warehouse_id,p_product_id,0,0) on conflict do nothing;
  select * into v_stock from public.warehouse_stock
  where warehouse_id=p_warehouse_id and product_id=p_product_id for update;
  v_new_qty := v_stock.quantity + p_quantity_delta;
  if v_new_qty < v_stock.reserved_quantity then
    raise exception 'adjustment_would_reduce_stock_below_reserved_quantity' using errcode='P0001';
  end if;

  update public.warehouse_stock set quantity=v_new_qty,updated_at=now()
  where warehouse_id=p_warehouse_id and product_id=p_product_id;
  insert into public.stock_movements(warehouse_id,product_id,movement_type,quantity_delta,
    reference_type,idempotency_key,notes,created_by)
  values(p_warehouse_id,p_product_id,'adjustment',p_quantity_delta,'manual',
    p_idempotency_key,p_notes,p_actor_id);
  insert into public.audit_logs(actor_id,action,table_name,record_id,new_data)
  values(p_actor_id,'inventory.adjust','warehouse_stock',p_product_id::text,
    jsonb_build_object('warehouse_id',p_warehouse_id,'delta',p_quantity_delta,'new_quantity',v_new_qty));

  v_result := jsonb_build_object('ok',true,'product_id',p_product_id,
    'warehouse_id',p_warehouse_id,'quantity',v_new_qty);
  update public.operation_idempotency set response_json=v_result where idempotency_key=p_idempotency_key;
  return v_result;
end;
$$;

create or replace function public.receive_purchase_transaction(
  p_actor_id uuid,
  p_idempotency_key text,
  p_supplier_id uuid,
  p_warehouse_id uuid,
  p_items jsonb,
  p_discount numeric default 0,
  p_tax numeric default 0,
  p_paid numeric default 0,
  p_payment_method text default null,
  p_notes text default null
) returns jsonb
language plpgsql
security invoker
set search_path = public, pg_temp
as $$
declare
  v_existing public.operation_idempotency%rowtype;
  v_purchase_id uuid := gen_random_uuid();
  v_purchase_number text;
  v_subtotal numeric(18,2);
  v_total numeric(18,2);
  v_item record;
  v_product public.products%rowtype;
  v_result jsonb;
begin
  if p_actor_id is null or p_idempotency_key is null or length(p_idempotency_key)<16
    or jsonb_typeof(p_items)<>'array' or jsonb_array_length(p_items)<1
    or jsonb_array_length(p_items)>300 or coalesce(p_discount,0)<0
    or coalesce(p_tax,0)<0 or coalesce(p_paid,0)<0 then
    raise exception 'invalid_purchase_request' using errcode='22023';
  end if;
  if p_paid>0 and p_payment_method not in ('cash','bank_transfer','card','other') then
    raise exception 'invalid_payment_method' using errcode='22023';
  end if;
  if exists(
    select 1 from jsonb_to_recordset(p_items) as x(product_id uuid,quantity numeric,unit_cost numeric,discount_amount numeric)
    where product_id is null or quantity is null or quantity<=0 or unit_cost is null or unit_cost<0
      or coalesce(discount_amount,0)<0 or coalesce(discount_amount,0)>quantity*unit_cost
  ) then raise exception 'invalid_purchase_line' using errcode='22023'; end if;

  insert into public.operation_idempotency(idempotency_key,operation_type,actor_id)
  values(p_idempotency_key,'receive_purchase',p_actor_id) on conflict do nothing;
  select * into v_existing from public.operation_idempotency
  where idempotency_key=p_idempotency_key for update;
  if v_existing.operation_type<>'receive_purchase' or v_existing.actor_id<>p_actor_id then
    raise exception 'idempotency_key_already_used' using errcode='23505';
  end if;
  if v_existing.response_json is not null then return v_existing.response_json; end if;

  if not exists(select 1 from public.suppliers where id=p_supplier_id and is_active) then
    raise exception 'supplier_not_found_or_inactive' using errcode='23503';
  end if;
  if not exists(select 1 from public.warehouses where id=p_warehouse_id and is_active) then
    raise exception 'warehouse_not_found_or_inactive' using errcode='23503';
  end if;

  select round(coalesce(sum(x.quantity*x.unit_cost-coalesce(x.discount_amount,0)),0),2)
  into v_subtotal
  from jsonb_to_recordset(p_items) as x(product_id uuid,quantity numeric,unit_cost numeric,discount_amount numeric);
  if v_subtotal<=0 or p_discount>v_subtotal then
    raise exception 'invalid_purchase_total' using errcode='22023';
  end if;
  v_total:=round(v_subtotal-p_discount+p_tax,2);
  if p_paid>v_total then raise exception 'paid_amount_exceeds_total' using errcode='22023'; end if;

  v_purchase_number:='PUR-'||to_char(now(),'YYYYMMDD')||'-'||upper(substr(replace(v_purchase_id::text,'-',''),1,8));
  insert into public.purchases(id,purchase_number,supplier_id,warehouse_id,created_by,status,
    subtotal,discount_amount,tax_amount,total_amount,paid_amount,currency,notes,idempotency_key)
  values(v_purchase_id,v_purchase_number,p_supplier_id,p_warehouse_id,p_actor_id,'received',
    v_subtotal,p_discount,p_tax,v_total,p_paid,'YER',p_notes,p_idempotency_key);

  for v_item in
    select * from jsonb_to_recordset(p_items) as x(product_id uuid,quantity numeric,unit_cost numeric,discount_amount numeric)
    order by product_id
  loop
    select * into v_product from public.products where id=v_item.product_id and is_active for share;
    if not found then raise exception 'product_not_found_or_inactive' using errcode='23503'; end if;
    insert into public.purchase_items(purchase_id,product_id,product_name_snapshot,sku_snapshot,
      quantity,unit_cost,discount_amount,line_total)
    values(v_purchase_id,v_product.id,v_product.name,v_product.sku,v_item.quantity,v_item.unit_cost,
      coalesce(v_item.discount_amount,0),round(v_item.quantity*v_item.unit_cost-coalesce(v_item.discount_amount,0),2));
    if v_product.track_stock then
      insert into public.warehouse_stock(warehouse_id,product_id,quantity,reserved_quantity)
      values(p_warehouse_id,v_product.id,0,0) on conflict do nothing;
      update public.warehouse_stock set quantity=quantity+v_item.quantity,updated_at=now()
      where warehouse_id=p_warehouse_id and product_id=v_product.id;
      insert into public.stock_movements(warehouse_id,product_id,movement_type,quantity_delta,
        reference_type,reference_id,idempotency_key,notes,created_by)
      values(p_warehouse_id,v_product.id,'purchase',v_item.quantity,'purchases',v_purchase_id,
        p_idempotency_key||':'||v_product.id::text,p_notes,p_actor_id)
      on conflict(idempotency_key) do nothing;
    end if;
  end loop;

  if p_paid>0 then
    insert into public.supplier_payments(payment_number,supplier_id,purchase_id,payment_method,
      amount,currency,paid_by,notes,idempotency_key)
    values('SPAY-'||upper(substr(replace(gen_random_uuid()::text,'-',''),1,10)),
      p_supplier_id,v_purchase_id,p_payment_method,p_paid,'YER',p_actor_id,p_notes,
      p_idempotency_key||':payment');
  end if;

  insert into public.audit_logs(actor_id,action,table_name,record_id,new_data)
  values(p_actor_id,'purchase.receive','purchases',v_purchase_id::text,
    jsonb_build_object('purchase_number',v_purchase_number,'total_amount',v_total,'paid_amount',p_paid));
  v_result:=jsonb_build_object('ok',true,'purchase_id',v_purchase_id,
    'purchase_number',v_purchase_number,'total_amount',v_total,'paid_amount',p_paid,'currency','YER');
  update public.operation_idempotency set response_json=v_result where idempotency_key=p_idempotency_key;
  return v_result;
end;
$$;

revoke all on function public.create_sale_transaction(uuid,text,uuid,jsonb,uuid,numeric,numeric,numeric,text,text) from public, anon, authenticated;
revoke all on function public.adjust_inventory_transaction(uuid,text,uuid,uuid,numeric,text) from public, anon, authenticated;
revoke all on function public.receive_purchase_transaction(uuid,text,uuid,uuid,jsonb,numeric,numeric,numeric,text,text) from public, anon, authenticated;
grant execute on function public.create_sale_transaction(uuid,text,uuid,jsonb,uuid,numeric,numeric,numeric,text,text) to service_role;
grant execute on function public.adjust_inventory_transaction(uuid,text,uuid,uuid,numeric,text) to service_role;
grant execute on function public.receive_purchase_transaction(uuid,text,uuid,uuid,jsonb,numeric,numeric,numeric,text,text) to service_role;
