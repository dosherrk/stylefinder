-- Personal Android profile data is private and account-scoped. Product catalog/style
-- definitions, source photos, and provider API keys are deliberately not stored here.
create table if not exists public.app_user_data (
    user_id uuid primary key references auth.users (id) on delete cascade,
    data jsonb not null default '{"schemaVersion":1,"favoriteItems":[],"favoriteOutfits":[],"latestAnalysis":null,"analysisUpdatedAt":0,"stylePreferences":{"styleId":"casual","season":"all","gender":"any","updatedAt":0},"preferencesUpdatedAt":0,"clientUpdatedAt":0}'::jsonb,
    updated_at timestamptz not null default now(),
    constraint app_user_data_object_check check (jsonb_typeof(data) = 'object'),
    constraint app_user_data_size_check check (octet_length(data::text) <= 4194304)
);

alter table public.app_user_data enable row level security;

revoke all on table public.app_user_data from public, anon;
grant select, insert, update on table public.app_user_data to authenticated;

drop policy if exists app_user_data_select_own on public.app_user_data;
create policy app_user_data_select_own
    on public.app_user_data for select to authenticated
    using (auth.uid() = user_id);

drop policy if exists app_user_data_insert_own on public.app_user_data;
create policy app_user_data_insert_own
    on public.app_user_data for insert to authenticated
    with check (auth.uid() = user_id);

drop policy if exists app_user_data_update_own on public.app_user_data;
create policy app_user_data_update_own
    on public.app_user_data for update to authenticated
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

comment on table public.app_user_data is
    'Private account-scoped personal app data. RLS restricts rows to auth.uid(); no photos or API keys.';
