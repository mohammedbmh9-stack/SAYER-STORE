-- Limit employee self-service profile updates to non-privileged fields.
-- Administrative changes are performed by the trusted employee-admin Edge Function.
revoke all privileges on table public.profiles from anon, authenticated;
grant select on table public.profiles to authenticated;
grant update (full_name, phone) on table public.profiles to authenticated;
