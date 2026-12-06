-- ChaChaChat: group voice/video calls (run once in Supabase -> SQL Editor). Safe to run twice.
-- Up to 4 people per call. Audio/video goes straight between phones; the connection
-- details exchanged here are locked with each pair's chat key, so the server can't read them.

create table if not exists public.group_calls (
  id          uuid primary key default gen_random_uuid(),
  group_id    uuid not null references public.groups(id) on delete cascade,
  started_by  uuid not null references public.profiles(id) on delete cascade,
  kind        text not null check (kind in ('audio','video')),
  status      text not null default 'active' check (status in ('active','ended')),
  created_at  timestamptz not null default now(),
  ended_at    timestamptz
);
create index if not exists group_calls_group_idx on public.group_calls (group_id, created_at desc);

create table if not exists public.group_call_parts (
  call_id    uuid not null references public.group_calls(id) on delete cascade,
  user_id    uuid not null references public.profiles(id) on delete cascade,
  joined_at  timestamptz not null default now(),
  left_at    timestamptz,
  primary key (call_id, user_id)
);

create table if not exists public.group_call_signals (
  id          uuid primary key default gen_random_uuid(),
  call_id     uuid not null references public.group_calls(id) on delete cascade,
  from_id     uuid not null references public.profiles(id) on delete cascade,
  to_id       uuid not null references public.profiles(id) on delete cascade,
  kind        text not null check (kind in ('offer','answer')),
  iv          text not null,
  data        text not null,
  created_at  timestamptz not null default now()
);
create index if not exists group_call_signals_to_idx on public.group_call_signals (to_id, created_at desc);

create or replace function public.is_call_member(cid uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from group_calls c join group_members m on m.group_id = c.group_id
                 where c.id = cid and m.user_id = auth.uid());
$$;
grant execute on function public.is_call_member(uuid) to authenticated;

alter table public.group_calls enable row level security;
alter table public.group_call_parts enable row level security;
alter table public.group_call_signals enable row level security;

drop policy if exists "see group calls" on public.group_calls;
create policy "see group calls" on public.group_calls for select to authenticated using (public.is_call_member(id));
drop policy if exists "start group call" on public.group_calls;
create policy "start group call" on public.group_calls for insert to authenticated
  with check (started_by = auth.uid() and public.is_group_member(group_id) and status = 'active');
drop policy if exists "update group call" on public.group_calls;
create policy "update group call" on public.group_calls for update to authenticated
  using (public.is_call_member(id)) with check (true);

drop policy if exists "see call parts" on public.group_call_parts;
create policy "see call parts" on public.group_call_parts for select to authenticated using (public.is_call_member(call_id));
drop policy if exists "join call" on public.group_call_parts;
create policy "join call" on public.group_call_parts for insert to authenticated
  with check (user_id = auth.uid() and public.is_call_member(call_id));
drop policy if exists "leave call" on public.group_call_parts;
create policy "leave call" on public.group_call_parts for update to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());

drop policy if exists "see my signals" on public.group_call_signals;
create policy "see my signals" on public.group_call_signals for select to authenticated
  using (from_id = auth.uid() or to_id = auth.uid());
drop policy if exists "send signal" on public.group_call_signals;
create policy "send signal" on public.group_call_signals for insert to authenticated
  with check (from_id = auth.uid() and public.is_call_member(call_id));
drop policy if exists "clean signals" on public.group_call_signals;
create policy "clean signals" on public.group_call_signals for delete to authenticated
  using (from_id = auth.uid() or to_id = auth.uid());

grant select, insert on public.group_calls to authenticated;
grant update (status, ended_at) on public.group_calls to authenticated;
grant select, insert on public.group_call_parts to authenticated;
grant update (joined_at, left_at) on public.group_call_parts to authenticated;
grant select, insert, delete on public.group_call_signals to authenticated;
grant select on public.group_calls, public.group_call_parts to service_role;
grant select on public.groups, public.group_members to service_role;

-- at most 4 people in a call
create or replace function public.guard_call_parts() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if new.left_at is null and (select count(*) from group_call_parts
       where call_id = new.call_id and left_at is null and user_id <> new.user_id) >= 4 - 1 then
    raise exception 'call is full';
  end if;
  return new;
end $$;
drop trigger if exists gcall_parts_guard on public.group_call_parts;
create trigger gcall_parts_guard before insert or update of left_at on public.group_call_parts
  for each row execute function public.guard_call_parts();

alter table public.group_calls replica identity full;
alter table public.group_call_parts replica identity full;
do $$ begin alter publication supabase_realtime add table public.group_calls; exception when duplicate_object then null; end $$;
do $$ begin alter publication supabase_realtime add table public.group_call_parts; exception when duplicate_object then null; end $$;
do $$ begin alter publication supabase_realtime add table public.group_call_signals; exception when duplicate_object then null; end $$;

-- ring the other members' phones (new call) and stop the ringing (call over)
create or replace function public.notify_gcall_push() returns trigger
language plpgsql security definer set search_path = public, extensions as $$
begin
  if tg_op = 'INSERT' or (old.status = 'active' and new.status = 'ended') then
    perform net.http_post(
      url     := 'https://yyhzqgbjywbiswatlrwh.supabase.co/functions/v1/push',
      headers := jsonb_build_object('Content-Type', 'application/json',
                                    'x-push-secret', '8RG71ox_7sVo0b2Pu8TOrheACcSJBYgZ'),
      body    := jsonb_build_object('gcall', to_jsonb(new))
    );
  end if;
  return new;
end $$;
drop trigger if exists gcalls_push on public.group_calls;
create trigger gcalls_push after insert or update of status on public.group_calls
  for each row execute function public.notify_gcall_push();
