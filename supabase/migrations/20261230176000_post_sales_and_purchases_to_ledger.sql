-- Post sales, COGS, inventory purchases and supplier balances into the general ledger.
alter table public.sale_items
  add column if not exists unit_cost_snapshot numeric(18,2) not null default 0
  check (unit_cost_snapshot >= 0);
alter table public.sales
  add column if not exists accounting_entry_id uuid references public.journal_entries(id) on delete set null;
alter table public.purchases
  add column if not exists accounting_entry_id uuid references public.journal_entries(id) on delete set null;

insert into public.accounts(code,name_ar,account_type,is_system,is_active)
values
 ('1130','متحصلات بطاقات','asset',true,true),
 ('1140','وسائل دفع إلكترونية أخرى','asset',true,true)
on conflict(code) do nothing;

update public.accounts child
set parent_id=parent.id
from public.accounts parent
where child.code in ('1130','1140') and parent.code='1100'
  and child.parent_id is null;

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
  v_movement record;
  v_product public.products%rowtype;
  v_stock public.warehouse_stock%rowtype;
  v_line_total numeric(18,2);
  v_result jsonb;
  v_cogs numeric(18,2) := 0;
  v_accounting_entry_id uuid := gen_random_uuid();
  v_accounting_number text;
  v_revenue_account_id uuid;
  v_receivable_account_id uuid;
  v_inventory_account_id uuid;
  v_cogs_account_id uuid;
  v_cash_account_id uuid;
  v_cash_code text;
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
  if coalesce(p_tax,0) <> 0 then
    raise exception 'sales_tax_not_configured' using errcode='22023';
  end if;
  if p_paid > 0 and p_payment_method not in ('cash','bank_transfer','card','other') then
    raise exception 'invalid_payment_method' using errcode='22023';
  end if;

  insert into public.operation_idempotency(idempotency_key,operation_type,actor_id)
  values(p_idempotency_key,'create_sale',p_actor_id)
  on conflict do nothing;
  select * into v_existing from public.operation_idempotency
  where idempotency_key=p_idempotency_key for update;
  if v_existing.operation_type <> 'create_sale' or v_existing.actor_id <> p_actor_id then
    raise exception 'idempotency_key_already_used' using errcode='23505';
  end if;
  if v_existing.response_json is not null then return v_existing.response_json; end if;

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

  if p_paid < v_total and p_customer_id is null then
    raise exception 'customer_required_for_credit_sale' using errcode='22023';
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
    where id=v_item.product_id and is_active for share;
    if not found then
      raise exception 'product_not_found_or_inactive' using errcode='23503';
    end if;

    v_line_total := round(v_item.quantity*v_item.unit_price-coalesce(v_item.discount_amount,0),2);
    insert into public.sale_items(sale_id,product_id,product_name_snapshot,sku_snapshot,
      quantity,unit_price,discount_amount,line_total,unit_cost_snapshot)
    values(v_sale_id,v_product.id,v_product.name,v_product.sku,v_item.quantity,
      v_item.unit_price,coalesce(v_item.discount_amount,0),v_line_total,
      case when v_product.track_stock then coalesce(v_product.cost_price,0) else 0 end);

    if v_product.track_stock then
      insert into public.warehouse_stock(warehouse_id,product_id,quantity,reserved_quantity)
      values(p_warehouse_id,v_product.id,0,0)
      on conflict(warehouse_id,product_id) do nothing;
      select * into v_stock from public.warehouse_stock
      where warehouse_id=p_warehouse_id and product_id=v_product.id for update;
      if v_stock.quantity-v_stock.reserved_quantity < v_item.quantity then
        raise exception 'insufficient_stock_for_product:%',v_product.name using errcode='P0001';
      end if;
      update public.warehouse_stock
      set quantity=quantity-v_item.quantity,updated_at=now()
      where warehouse_id=p_warehouse_id and product_id=v_product.id;
    end if;
  end loop;

  for v_movement in
    select x.product_id, sum(x.quantity) as total_quantity
    from jsonb_to_recordset(p_items) as x(product_id uuid, quantity numeric, unit_price numeric, discount_amount numeric)
    group by x.product_id
    order by x.product_id
  loop
    select * into v_product from public.products
    where id=v_movement.product_id and is_active;
    if v_product.track_stock then
      insert into public.stock_movements(warehouse_id,product_id,movement_type,quantity_delta,
        reference_type,reference_id,idempotency_key,notes,created_by)
      values(p_warehouse_id,v_product.id,'sale',-v_movement.total_quantity,'sales',v_sale_id,
        p_idempotency_key || ':' || v_product.id::text,p_notes,p_actor_id)
      on conflict do nothing;
    end if;
  end loop;

  if p_paid > 0 then
    insert into public.payments(payment_number,customer_id,sale_id,payment_method,
      amount,currency,received_by,notes)
    values('PAY-' || upper(substr(replace(gen_random_uuid()::text,'-',''),1,10)),
      p_customer_id,v_sale_id,p_payment_method,p_paid,'YER',p_actor_id,p_notes);
  end if;

  -- Post the sale invoice and cost of goods sold in the same database transaction.
  select id into v_revenue_account_id from public.accounts where code='4100' and is_active;
  select id into v_inventory_account_id from public.accounts where code='1300' and is_active;
  select id into v_cogs_account_id from public.accounts where code='5100' and is_active;
  if v_revenue_account_id is null then raise exception 'sales_revenue_account_missing'; end if;
  if v_total > p_paid then
    select id into v_receivable_account_id from public.accounts where code='1200' and is_active;
    if v_receivable_account_id is null then raise exception 'receivables_account_missing'; end if;
  end if;
  if p_paid > 0 then
    v_cash_code := case p_payment_method
      when 'cash' then '1110'
      when 'bank_transfer' then '1120'
      when 'card' then '1130'
      else '1140'
    end;
    select id into v_cash_account_id from public.accounts where code=v_cash_code and is_active;
    if v_cash_account_id is null then raise exception 'payment_account_missing'; end if;
  end if;

  select round(coalesce(sum(quantity * unit_cost_snapshot),0),2)
  into v_cogs from public.sale_items where sale_id=v_sale_id;

  v_accounting_number := 'JE-' || to_char(current_date,'YYYYMMDD') || '-' ||
    upper(substr(replace(v_accounting_entry_id::text,'-',''),1,8));
  insert into public.journal_entries(id,entry_number,entry_date,description,source_type,
    source_id,status,created_by,posted_at)
  values(v_accounting_entry_id,v_accounting_number,current_date,
    'ترحيل فاتورة بيع ' || v_invoice,'sale',v_sale_id,'posted',p_actor_id,now());

  if p_paid > 0 then
    insert into public.journal_lines(journal_entry_id,account_id,description,debit,credit)
    values(v_accounting_entry_id,v_cash_account_id,'متحصلات فاتورة ' || v_invoice,p_paid,0);
  end if;
  if v_total > p_paid then
    insert into public.journal_lines(journal_entry_id,account_id,description,debit,credit)
    values(v_accounting_entry_id,v_receivable_account_id,'ذمم فاتورة ' || v_invoice,v_total-p_paid,0);
  end if;
  insert into public.journal_lines(journal_entry_id,account_id,description,debit,credit)
  values(v_accounting_entry_id,v_revenue_account_id,'إيرادات فاتورة ' || v_invoice,0,v_total);

  if v_cogs > 0 then
    if v_inventory_account_id is null or v_cogs_account_id is null then
      raise exception 'inventory_or_cogs_account_missing';
    end if;
    insert into public.journal_lines(journal_entry_id,account_id,description,debit,credit)
    values
      (v_accounting_entry_id,v_cogs_account_id,'تكلفة بضاعة فاتورة ' || v_invoice,v_cogs,0),
      (v_accounting_entry_id,v_inventory_account_id,'تخفيض المخزون لفاتورة ' || v_invoice,0,v_cogs);
  end if;

  update public.sales set accounting_entry_id=v_accounting_entry_id where id=v_sale_id;

  insert into public.audit_logs(actor_id,action,table_name,record_id,new_data)
  values(p_actor_id,'sale.create','sales',v_sale_id::text,
    jsonb_build_object('invoice_number',v_invoice,'total_amount',v_total,
      'paid_amount',p_paid,'accounting_entry_id',v_accounting_entry_id));

  v_result := jsonb_build_object('ok',true,'sale_id',v_sale_id,'invoice_number',v_invoice,
    'subtotal',v_subtotal,'total_amount',v_total,'paid_amount',p_paid,'currency','YER');
  update public.operation_idempotency set response_json=v_result
  where idempotency_key=p_idempotency_key;
  return v_result;
end;
$$;;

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
  v_movement record;
  v_product public.products%rowtype;
  v_result jsonb;
  v_inventory_subtotal numeric(18,2) := 0;
  v_nonstock_subtotal numeric(18,2) := 0;
  v_inventory_debit numeric(18,2) := 0;
  v_nonstock_debit numeric(18,2) := 0;
  v_accounting_entry_id uuid := gen_random_uuid();
  v_accounting_number text;
  v_inventory_account_id uuid;
  v_nonstock_account_id uuid;
  v_payables_account_id uuid;
  v_cash_account_id uuid;
  v_cash_code text;
begin
  if p_actor_id is null or p_idempotency_key is null or length(p_idempotency_key)<16
    or jsonb_typeof(p_items)<>'array' or jsonb_array_length(p_items)<1
    or jsonb_array_length(p_items)>300 or coalesce(p_discount,0)<0
    or coalesce(p_tax,0)<0 or coalesce(p_paid,0)<0 then
    raise exception 'invalid_purchase_request' using errcode='22023';
  end if;
  if coalesce(p_tax,0) <> 0 then
    raise exception 'purchase_tax_not_configured' using errcode='22023';
  end if;
  if p_paid>0 and p_payment_method not in ('cash','bank_transfer','card','other') then
    raise exception 'invalid_payment_method' using errcode='22023';
  end if;
  if exists(
    select 1 from jsonb_to_recordset(p_items) as x(product_id uuid,quantity numeric,unit_cost numeric,discount_amount numeric)
    where product_id is null or quantity is null or quantity<=0 or unit_cost is null or unit_cost<0
      or coalesce(discount_amount,0)<0 or coalesce(discount_amount,0)>quantity*unit_cost
  ) then
    raise exception 'invalid_purchase_line' using errcode='22023';
  end if;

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
  if v_total <= 0 then raise exception 'invalid_purchase_total' using errcode='22023'; end if;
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
    end if;
  end loop;

  for v_movement in
    select x.product_id, sum(x.quantity) as total_quantity
    from jsonb_to_recordset(p_items) as x(product_id uuid,quantity numeric,unit_cost numeric,discount_amount numeric)
    group by x.product_id
    order by x.product_id
  loop
    select * into v_product from public.products
    where id=v_movement.product_id and is_active;
    if v_product.track_stock then
      insert into public.stock_movements(warehouse_id,product_id,movement_type,quantity_delta,
        reference_type,reference_id,idempotency_key,notes,created_by)
      values(p_warehouse_id,v_product.id,'purchase',v_movement.total_quantity,'purchases',v_purchase_id,
        p_idempotency_key || ':' || v_product.id::text,p_notes,p_actor_id)
      on conflict do nothing;
    end if;
  end loop;

  -- Post stock and non-stock purchase costs, cash settlement and supplier payable.
  select
    round(coalesce(sum(case when pr.track_stock then pi.line_total else 0 end),0),2),
    round(coalesce(sum(case when not pr.track_stock then pi.line_total else 0 end),0),2)
  into v_inventory_subtotal,v_nonstock_subtotal
  from public.purchase_items pi
  join public.products pr on pr.id=pi.product_id
  where pi.purchase_id=v_purchase_id;

  if v_subtotal > 0 then
    v_inventory_debit := round(v_inventory_subtotal * (v_subtotal-p_discount) / v_subtotal,2);
    v_nonstock_debit := (v_subtotal-p_discount)-v_inventory_debit;
  end if;

  select id into v_inventory_account_id from public.accounts where code='1300' and is_active;
  select id into v_nonstock_account_id from public.accounts where code='6100' and is_active;
  select id into v_payables_account_id from public.accounts where code='2100' and is_active;
  if v_inventory_debit > 0 and v_inventory_account_id is null then
    raise exception 'inventory_account_missing';
  end if;
  if v_nonstock_debit > 0 and v_nonstock_account_id is null then
    raise exception 'operating_expense_account_missing';
  end if;
  if v_total > p_paid and v_payables_account_id is null then
    raise exception 'supplier_payables_account_missing';
  end if;
  if p_paid > 0 then
    v_cash_code := case p_payment_method
      when 'cash' then '1110'
      when 'bank_transfer' then '1120'
      when 'card' then '1130'
      else '1140'
    end;
    select id into v_cash_account_id from public.accounts where code=v_cash_code and is_active;
    if v_cash_account_id is null then raise exception 'payment_account_missing'; end if;
  end if;

  v_accounting_number := 'JE-' || to_char(current_date,'YYYYMMDD') || '-' ||
    upper(substr(replace(v_accounting_entry_id::text,'-',''),1,8));
  insert into public.journal_entries(id,entry_number,entry_date,description,source_type,
    source_id,status,created_by,posted_at)
  values(v_accounting_entry_id,v_accounting_number,current_date,
    'ترحيل مشتريات ' || v_purchase_number,'purchase',v_purchase_id,'posted',p_actor_id,now());

  if v_inventory_debit > 0 then
    insert into public.journal_lines(journal_entry_id,account_id,description,debit,credit)
    values(v_accounting_entry_id,v_inventory_account_id,'إضافة تكلفة إلى المخزون',v_inventory_debit,0);
  end if;
  if v_nonstock_debit > 0 then
    insert into public.journal_lines(journal_entry_id,account_id,description,debit,credit)
    values(v_accounting_entry_id,v_nonstock_account_id,'تكلفة أصناف غير مخزنية',v_nonstock_debit,0);
  end if;
  if p_paid > 0 then
    insert into public.journal_lines(journal_entry_id,account_id,description,debit,credit)
    values(v_accounting_entry_id,v_cash_account_id,'سداد مشتريات ' || v_purchase_number,0,p_paid);
  end if;
  if v_total > p_paid then
    insert into public.journal_lines(journal_entry_id,account_id,description,debit,credit)
    values(v_accounting_entry_id,v_payables_account_id,'ذمم مورد مشتريات ' || v_purchase_number,0,v_total-p_paid);
  end if;

  update public.purchases set accounting_entry_id=v_accounting_entry_id
  where id=v_purchase_id;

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
