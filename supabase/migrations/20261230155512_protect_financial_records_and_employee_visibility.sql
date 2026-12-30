-- Keep financial records append-only through trusted transactional RPCs.
drop policy if exists "authorized insert expenses" on public.expenses;
drop policy if exists "authorized update expenses" on public.expenses;
drop policy if exists "authorized delete expenses" on public.expenses;

drop policy if exists "employees read own employee record" on public.employees;
create policy "employees read own or managers read all" on public.employees
for select to authenticated
using (
  profile_id = (select auth.uid())
  or (select public.has_any_role(array['owner','manager']))
);
