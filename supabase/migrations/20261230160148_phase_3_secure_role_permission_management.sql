create or replace function public.replace_role_permissions(
  p_role_code text,
  p_permission_codes text[]
)
returns void
language plpgsql
security invoker
set search_path = public, pg_temp
as $$
begin
  if p_role_code not in ('manager', 'accountant', 'warehouse_keeper', 'salesperson') then
    raise exception 'Role permissions for this role cannot be changed';
  end if;

  if p_permission_codes is null then
    raise exception 'Permission list is required';
  end if;

  if exists (
    select 1
    from unnest(p_permission_codes) as requested(code)
    left join public.permissions p on p.code = requested.code
    where p.code is null
  ) then
    raise exception 'Unknown permission code';
  end if;

  delete from public.role_permissions
  where role_code = p_role_code;

  insert into public.role_permissions(role_code, permission_code)
  select p_role_code, requested.code
  from (select distinct unnest(p_permission_codes) as code) requested;
end;
$$;

revoke all on function public.replace_role_permissions(text, text[]) from public, anon, authenticated;
grant execute on function public.replace_role_permissions(text, text[]) to service_role;
