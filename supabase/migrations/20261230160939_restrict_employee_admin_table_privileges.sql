-- Restrict employee administration tables to read-only access from Android clients.
-- Mutations are performed through the authenticated employee-admin Edge Function.
revoke all privileges on table public.profiles from anon, authenticated;
grant select on table public.profiles to authenticated;
grant update (full_name, phone) on table public.profiles to authenticated;

revoke all privileges on table public.employees from anon, authenticated;
grant select on table public.employees to authenticated;

revoke all privileges on table public.permissions from anon, authenticated;
grant select on table public.permissions to authenticated;

revoke all privileges on table public.role_permissions from anon, authenticated;
grant select on table public.role_permissions to authenticated;

revoke all privileges on table public.audit_logs from anon, authenticated;
grant select on table public.audit_logs to authenticated;
