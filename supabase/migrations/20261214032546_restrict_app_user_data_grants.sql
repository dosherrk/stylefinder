-- Supabase default privileges may grant more than the app needs on new public tables.
revoke all on table public.app_user_data from public, anon, authenticated;
grant select, insert, update on table public.app_user_data to authenticated;
