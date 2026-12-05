-- ChaChaChat: push notifications (run once in Supabase -> SQL Editor)
-- Every new message calls the "push" Edge Function, which wakes the recipient's
-- phone through Firebase. The push carries only the ENCRYPTED message; the phone
-- unlocks it itself, so Google and Supabase never see the text.

create extension if not exists pg_net with schema extensions;

-- One row per phone (FCM token). Only reachable through the two functions below.
create table if not exists public.push_tokens (
  token       text primary key,
  user_id     uuid not null references public.profiles(id) on delete cascade,
  updated_at  timestamptz not null default now()
);
alter table public.push_tokens enable row level security;   -- no policies: clients can't read it

create or replace function public.register_push(t text) returns void
language sql security definer set search_path = public as $$
  insert into push_tokens (token, user_id) values (t, auth.uid())
  on conflict (token) do update set user_id = excluded.user_id, updated_at = now();
$$;

create or replace function public.unregister_push(t text) returns void
language sql security definer set search_path = public as $$
  delete from push_tokens where token = t and user_id = auth.uid();
$$;

revoke all on function public.register_push(text)   from public, anon;
revoke all on function public.unregister_push(text) from public, anon;
grant execute on function public.register_push(text)   to authenticated;
grant execute on function public.unregister_push(text) to authenticated;

-- The Edge Function's admin role also needs explicit access on newer projects.
grant usage on schema public to service_role;
grant select, delete on public.push_tokens to service_role;
grant select on public.profiles to service_role;

-- Fire the Edge Function on every new message.
create or replace function public.notify_push() returns trigger
language plpgsql security definer set search_path = public, extensions as $$
begin
  perform net.http_post(
    url     := 'https://yyhzqgbjywbiswatlrwh.supabase.co/functions/v1/push',
    headers := jsonb_build_object('Content-Type', 'application/json',
                                  'x-push-secret', '8RG71ox_7sVo0b2Pu8TOrheACcSJBYgZ'),
    body    := jsonb_build_object('record', to_jsonb(new))
  );
  return new;
end $$;

drop trigger if exists messages_push on public.messages;
create trigger messages_push after insert on public.messages
  for each row execute function public.notify_push();
