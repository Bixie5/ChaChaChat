-- ChaChaChat: audio + video calls (run once in Supabase -> SQL Editor). Safe to run twice.
-- The call offer/answer (which contains the call's encryption fingerprints) is itself
-- encrypted with the chat key, so the server can't sit in the middle of a call.

create table if not exists public.calls (
  id           uuid primary key default gen_random_uuid(),
  caller       uuid not null references public.profiles(id) on delete cascade,
  callee       uuid not null references public.profiles(id) on delete cascade,
  kind         text not null check (kind in ('audio','video')),
  offer_iv     text not null,
  offer        text not null,
  answer_iv    text,
  answer       text,
  status       text not null default 'ringing'
               check (status in ('ringing','accepted','declined','ended','missed','busy')),
  created_at   timestamptz not null default now(),
  answered_at  timestamptz,
  ended_at     timestamptz
);
create index if not exists calls_callee_idx on public.calls (callee, created_at desc);
create index if not exists calls_caller_idx on public.calls (caller, created_at desc);

alter table public.calls enable row level security;

drop policy if exists "see own calls" on public.calls;
create policy "see own calls" on public.calls
  for select to authenticated using (caller = auth.uid() or callee = auth.uid());

drop policy if exists "start calls as self" on public.calls;
create policy "start calls as self" on public.calls
  for insert to authenticated with check (caller = auth.uid() and status = 'ringing');

drop policy if exists "update own calls" on public.calls;
create policy "update own calls" on public.calls
  for update to authenticated using (caller = auth.uid() or callee = auth.uid())
  with check (caller = auth.uid() or callee = auth.uid());

grant select, insert on public.calls to authenticated;
grant update (answer_iv, answer, status, answered_at, ended_at) on public.calls to authenticated;
grant select on public.calls to service_role;

-- only the callee may answer; nobody can reopen a finished call
create or replace function public.guard_call_update() returns trigger
language plpgsql as $$
begin
  if auth.uid() is null then return new; end if;
  if (new.answer is distinct from old.answer or new.answer_iv is distinct from old.answer_iv)
     and auth.uid() <> old.callee then
    raise exception 'only the person being called can answer';
  end if;
  if old.status in ('declined','ended','missed','busy') and new.status is distinct from old.status then
    raise exception 'call already finished';
  end if;
  return new;
end $$;
drop trigger if exists calls_guard on public.calls;
create trigger calls_guard before update on public.calls
  for each row execute function public.guard_call_update();

-- live updates for the call screen
alter table public.calls replica identity full;
do $$ begin
  alter publication supabase_realtime add table public.calls;
exception when duplicate_object then null; end $$;

-- ring the callee's phone (new call) and stop ringing (call cancelled / answered elsewhere)
create or replace function public.notify_call_push() returns trigger
language plpgsql security definer set search_path = public, extensions as $$
begin
  if tg_op = 'INSERT' or (old.status = 'ringing' and new.status <> 'ringing') then
    perform net.http_post(
      url     := 'https://yyhzqgbjywbiswatlrwh.supabase.co/functions/v1/push',
      headers := jsonb_build_object('Content-Type', 'application/json',
                                    'x-push-secret', '8RG71ox_7sVo0b2Pu8TOrheACcSJBYgZ'),
      body    := jsonb_build_object('call', to_jsonb(new))
    );
  end if;
  return new;
end $$;

drop trigger if exists calls_push on public.calls;
create trigger calls_push after insert or update of status on public.calls
  for each row execute function public.notify_call_push();
