revoke all on function public.current_user_role() from public, anon;
revoke all on function public.has_any_role(text[]) from public, anon;
grant execute on function public.current_user_role() to authenticated;
grant execute on function public.has_any_role(text[]) to authenticated;
