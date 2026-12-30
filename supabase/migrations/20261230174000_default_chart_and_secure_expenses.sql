-- A small, idempotent base chart of accounts and secure expense posting.

insert into public.accounts(code,name_ar,account_type,is_system,is_active)
values
 ('1000','الأصول','asset',true,true),
 ('1100','النقدية والبنوك','asset',true,true),
 ('1110','الصندوق النقدي','asset',true,true),
 ('1120','الحساب البنكي','asset',true,true),
 ('1200','الذمم المدينة','asset',true,true),
 ('1300','المخزون','asset',true,true),
 ('2000','الخصوم','liability',true,true),
 ('2100','ذمم الموردين','liability',true,true),
 ('3000','حقوق الملكية','equity',true,true),
 ('3100','رأس المال','equity',true,true),
 ('4000','الإيرادات','revenue',true,true),
 ('4100','إيرادات المبيعات','revenue',true,true),
 ('5000','التكاليف والمصروفات','expense',true,true),
 ('5100','تكلفة البضاعة المباعة','expense',true,true),
 ('6000','المصروفات التشغيلية','expense',true,true),
 ('6100','مصروفات عامة','expense',true,true)
on conflict(code) do nothing;

update public.accounts child
set parent_id=parent.id
from public.accounts parent
where (child.code,parent.code) in (
 ('1100','1000'),('1110','1100'),('1120','1100'),('1200','1000'),('1300','1000'),
 ('2100','2000'),('3100','3000'),('4100','4000'),('5100','5000'),('6100','6000')
)
and child.parent_id is null;

alter table public.expenses add column if not exists idempotency_key text;
create unique index if not exists expenses_idempotency_key_uidx
  on public.expenses(idempotency_key) where idempotency_key is not null;

alter table public.expenses enable row level security;
revoke all on public.expenses from anon, authenticated;
grant select on public.expenses to authenticated;
grant all on public.expenses to service_role;

drop policy if exists "authorized read expenses" on public.expenses;
create policy "authorized read expenses" on public.expenses
for select to authenticated
using ((select public.has_any_role(array['owner','manager','accountant'])));

create or replace function public.create_expense_transaction(
  p_actor_id uuid,
  p_idempotency_key text,
  p_expense_account_id uuid,
  p_cash_account_id uuid,
  p_amount numeric,
  p_description text,
  p_expense_date date,
  p_payment_method text
) returns jsonb
language plpgsql
security invoker
set search_path = public, pg_temp
as $$
declare
  v_existing public.operation_idempotency%rowtype;
  v_expense_account public.accounts%rowtype;
  v_cash_account public.accounts%rowtype;
  v_expense_id uuid := gen_random_uuid();
  v_entry_id uuid := gen_random_uuid();
  v_expense_number text;
  v_entry_number text;
  v_result jsonb;
begin
  if p_actor_id is null or p_idempotency_key is null or length(p_idempotency_key)<16
    or p_amount is null or p_amount<=0
    or length(trim(coalesce(p_description,'')))<3
    or p_expense_date is null
    or p_payment_method not in ('cash','bank_transfer') then
    raise exception 'invalid_expense_request' using errcode='22023';
  end if;

  insert into public.operation_idempotency(idempotency_key,operation_type,actor_id)
  values(p_idempotency_key,'create_expense',p_actor_id)
  on conflict do nothing;
  select * into v_existing from public.operation_idempotency
  where idempotency_key=p_idempotency_key for update;
  if v_existing.operation_type<>'create_expense' or v_existing.actor_id<>p_actor_id then
    raise exception 'idempotency_key_already_used' using errcode='23505';
  end if;
  if v_existing.response_json is not null then return v_existing.response_json; end if;

  select * into v_expense_account from public.accounts
  where id=p_expense_account_id and is_active and account_type='expense'
  for share;
  if not found then raise exception 'expense_account_invalid' using errcode='23503'; end if;

  select * into v_cash_account from public.accounts
  where id=p_cash_account_id and is_active and account_type='asset'
    and code in ('1110','1120')
  for share;
  if not found then raise exception 'cash_account_invalid' using errcode='23503'; end if;

  if (p_payment_method='cash' and v_cash_account.code<>'1110')
    or (p_payment_method='bank_transfer' and v_cash_account.code<>'1120') then
    raise exception 'payment_method_cash_account_mismatch' using errcode='22023';
  end if;

  v_expense_number:='EXP-'||to_char(p_expense_date,'YYYYMMDD')||'-'||upper(substr(replace(v_expense_id::text,'-',''),1,8));
  v_entry_number:='JE-'||to_char(p_expense_date,'YYYYMMDD')||'-'||upper(substr(replace(v_entry_id::text,'-',''),1,8));

  insert into public.expenses(id,expense_number,account_id,description,amount,currency,
    expense_date,payment_method,created_by,idempotency_key)
  values(v_expense_id,v_expense_number,p_expense_account_id,trim(p_description),p_amount,
    'YER',p_expense_date,p_payment_method,p_actor_id,p_idempotency_key);

  insert into public.journal_entries(id,entry_number,entry_date,description,source_type,
    source_id,status,created_by,posted_at)
  values(v_entry_id,v_entry_number,p_expense_date,trim(p_description),'expense',
    v_expense_id,'posted',p_actor_id,now());

  insert into public.journal_lines(journal_entry_id,account_id,description,debit,credit)
  values
    (v_entry_id,p_expense_account_id,trim(p_description),p_amount,0),
    (v_entry_id,p_cash_account_id,trim(p_description),0,p_amount);

  insert into public.audit_logs(actor_id,action,table_name,record_id,new_data)
  values(p_actor_id,'expense.create','expenses',v_expense_id::text,
    jsonb_build_object('expense_number',v_expense_number,'amount',p_amount,
      'currency','YER','payment_method',p_payment_method,'journal_entry_id',v_entry_id));

  v_result:=jsonb_build_object('ok',true,'expense_id',v_expense_id,
    'expense_number',v_expense_number,'journal_entry_id',v_entry_id,
    'amount',p_amount,'currency','YER');
  update public.operation_idempotency set response_json=v_result
  where idempotency_key=p_idempotency_key;
  return v_result;
end;
$$;

revoke all on function public.create_expense_transaction(uuid,text,uuid,uuid,numeric,text,date,text) from public,anon,authenticated;
grant execute on function public.create_expense_transaction(uuid,text,uuid,uuid,numeric,text,date,text) to service_role;
