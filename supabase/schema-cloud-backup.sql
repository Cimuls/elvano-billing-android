-- Elvano Billing cloud backup metadata and private object storage.
-- Run in Supabase SQL Editor using the project owner account.
create extension if not exists pgcrypto;

create table if not exists public.cloud_backups (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references auth.users(id) on delete cascade,
  object_path text not null unique,
  schema_version integer not null check (schema_version = 1),
  checksum_sha256 text not null check (checksum_sha256 ~ '^[0-9a-f]{64}$'),
  size_bytes bigint not null check (size_bytes > 0 and size_bytes <= 52428800),
  created_at timestamptz not null default now()
);

alter table public.cloud_backups enable row level security;
revoke all on public.cloud_backups from anon;
grant select, insert, delete on public.cloud_backups to authenticated;

drop policy if exists "backup owner select" on public.cloud_backups;
create policy "backup owner select" on public.cloud_backups
  for select to authenticated using (owner_id = (select auth.uid()));
drop policy if exists "backup owner insert" on public.cloud_backups;
create policy "backup owner insert" on public.cloud_backups
  for insert to authenticated with check (owner_id = (select auth.uid()));
drop policy if exists "backup owner delete" on public.cloud_backups;
create policy "backup owner delete" on public.cloud_backups
  for delete to authenticated using (owner_id = (select auth.uid()));

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('elvano-backups', 'elvano-backups', false, 52428800, array['application/gzip'])
on conflict (id) do update set public = false, file_size_limit = 52428800,
  allowed_mime_types = array['application/gzip'];

drop policy if exists "backup objects select own folder" on storage.objects;
create policy "backup objects select own folder" on storage.objects
  for select to authenticated using (
    bucket_id = 'elvano-backups' and (storage.foldername(name))[1] = (select auth.uid())::text
  );
drop policy if exists "backup objects insert own folder" on storage.objects;
create policy "backup objects insert own folder" on storage.objects
  for insert to authenticated with check (
    bucket_id = 'elvano-backups' and (storage.foldername(name))[1] = (select auth.uid())::text
  );
drop policy if exists "backup objects delete own folder" on storage.objects;
create policy "backup objects delete own folder" on storage.objects
  for delete to authenticated using (
    bucket_id = 'elvano-backups' and (storage.foldername(name))[1] = (select auth.uid())::text
  );
