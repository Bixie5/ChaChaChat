-- ChaChaChat: group chats (run once in Supabase -> SQL Editor). Safe to run twice.
-- Messages in a group are still encrypted end to end: each message is locked separately
-- for every member with their own chat key, so the server never sees the text.
-- The server does know a group's name, picture and member list.

create table if not exists public.groups (
  id          uuid primary key default gen_random_uuid(),
  name        text not null check (char_length(name) between 1 and 40),
  avatar      text,
  owner       uuid not null references public.profiles(id) on delete cascade,
  created_at  timestamptz not null default now()
);
create table if not exists public.group_members (
  group_id  uuid not null references public.groups(id) on delete cascade,
  user_id   uuid not null references public.profiles(id) on delete cascade,
  added_at  timestamptz not null default now(),
  primary key (group_id, user_id)
);
create index if not exists group_members_user_idx on public.group_members (user_id);

-- helper functions (security definer = no policy recursion)
create or replace function public.is_group_member(gid uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from group_members where group_id = gid and user_id = auth.uid());
$$;
create or replace function public.is_group_owner(gid uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from groups where id = gid and owner = auth.uid());
$$;
grant execute on function public.is_group_member(uuid), public.is_group_owner(uuid) to authenticated;

alter table public.groups enable row level security;
alter table public.group_members enable row level security;

drop policy if exists "see my groups" on public.groups;
create policy "see my groups" on public.groups
  for select to authenticated using (owner = auth.uid() or public.is_group_member(id));
drop policy if exists "create group" on public.groups;
create policy "create group" on public.groups
  for insert to authenticated with check (owner = auth.uid());
drop policy if exists "owner edits group" on public.groups;
create policy "owner edits group" on public.groups
  for update to authenticated using (owner = auth.uid()) with check (true);
drop policy if exists "owner deletes group" on public.groups;
create policy "owner deletes group" on public.groups
  for delete to authenticated using (owner = auth.uid());

drop policy if exists "see members" on public.group_members;
create policy "see members" on public.group_members
  for select to authenticated using (public.is_group_member(group_id));
drop policy if exists "owner adds members" on public.group_members;
create policy "owner adds members" on public.group_members
  for insert to authenticated with check (public.is_group_owner(group_id));
drop policy if exists "leave or remove" on public.group_members;
create policy "leave or remove" on public.group_members
  for delete to authenticated using (user_id = auth.uid() or public.is_group_owner(group_id));

grant select, insert, update, delete on public.groups to authenticated;
grant select, insert, delete on public.group_members to authenticated;

alter table public.groups replica identity full;
alter table public.group_members replica identity full;
do $$ begin alter publication supabase_realtime add table public.groups;
exception when duplicate_object then null; end $$;
do $$ begin alter publication supabase_realtime add table public.group_members;
exception when duplicate_object then null; end $$;
