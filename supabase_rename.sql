-- ChaChaChat: change your name (run once in Supabase -> SQL Editor). Safe to run twice.
-- Lets friends' phones see a new name instantly (live updates on profiles).
grant select, insert, update on public.profiles to authenticated;
alter table public.profiles replica identity full;
do $$ begin
  alter publication supabase_realtime add table public.profiles;
exception when duplicate_object then null; end $$;
