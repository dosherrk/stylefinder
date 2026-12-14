-- StyleSense / GenAPI GPT Image 2.6 try-on schema.
-- Private result storage, account-level daily quota, and service-role-only data access.
-- Daily usage is keyed to an authenticated account and hard-limited to one
-- generation per Europe/Moscow calendar day. User photos are never persisted in Storage.

begin;

create table if not exists public.tryon_jobs (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  job_token_hash text not null,
  status text not null default 'created'
    check (status in ('created', 'submitting', 'processing', 'succeeded', 'failed', 'submission_unknown')),
  provider_request_id text,
  progress smallint not null default 0 check (progress between 0 and 100),
  result_path text,
  item_photo_ids text[] not null default '{}',
  item_roles jsonb not null default '[]'::jsonb,
  model_variant text not null default 'sunburst'
    check (model_variant in ('flare', 'sunburst')),
  image_size text not null default '1024x768' check (image_size = '1024x768'),
  quality text not null default 'high' check (quality = 'high'),
  provider_cost_rub numeric(10, 2),
  error_code text,
  last_polled_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  expires_at timestamptz not null default (now() + interval '24 hours'),
  constraint tryon_jobs_job_token_hash_sha256
    check (job_token_hash ~ '^[0-9a-f]{64}$'),
  constraint tryon_jobs_provider_request_id_digits
    check (provider_request_id is null or provider_request_id ~ '^[0-9]+$'),
  constraint tryon_jobs_item_count check (cardinality(item_photo_ids) between 1 and 15)
);

create unique index if not exists tryon_jobs_provider_request_id_uidx
  on public.tryon_jobs (provider_request_id)
  where provider_request_id is not null;

create index if not exists tryon_jobs_user_created_idx
  on public.tryon_jobs (user_id, created_at desc);

create index if not exists tryon_jobs_expires_at_idx
  on public.tryon_jobs (expires_at);

alter table public.tryon_jobs enable row level security;
revoke all on table public.tryon_jobs from anon, authenticated;
grant all on table public.tryon_jobs to service_role;

create table if not exists public.tryon_daily_usage (
  user_id uuid not null references auth.users(id) on delete cascade,
  quota_day date not null,
  request_count smallint not null default 0 check (request_count between 0 and 1),
  updated_at timestamptz not null default now(),
  primary key (user_id, quota_day)
);

create index if not exists tryon_daily_usage_quota_day_idx
  on public.tryon_daily_usage (quota_day);

alter table public.tryon_daily_usage enable row level security;
revoke all on table public.tryon_daily_usage from anon, authenticated;
grant all on table public.tryon_daily_usage to service_role;

-- Atomic account-based claim. The database itself enforces exactly one claim
-- per authenticated user per Europe/Moscow day; callers cannot raise the limit.
create or replace function public.tryon_claim_daily_slot(p_user_id uuid)
returns boolean
language plpgsql
security definer
set search_path = pg_catalog
as $$
declare
  v_count smallint;
  v_quota_day date := (clock_timestamp() at time zone 'Europe/Moscow')::date;
begin
  if p_user_id is null then
    raise exception 'invalid_tryon_quota_arguments';
  end if;

  insert into public.tryon_daily_usage as u (
    user_id,
    quota_day,
    request_count,
    updated_at
  ) values (
    p_user_id,
    v_quota_day,
    1,
    now()
  )
  on conflict (user_id, quota_day)
  do update set
    request_count = u.request_count + 1,
    updated_at = now()
  where u.request_count < 1
  returning request_count into v_count;

  return v_count is not null;
end;
$$;

revoke all on function public.tryon_claim_daily_slot(uuid) from public, anon, authenticated;
grant execute on function public.tryon_claim_daily_slot(uuid) to service_role;

-- Private bucket: generated results only; no client policies are created.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values (
  'tryon-private',
  'tryon-private',
  false,
  20971520,
  array['image/jpeg', 'image/png', 'image/webp']::text[]
)
on conflict (id) do update set
  name = excluded.name,
  public = false,
  file_size_limit = excluded.file_size_limit,
  allowed_mime_types = excluded.allowed_mime_types;

commit;
