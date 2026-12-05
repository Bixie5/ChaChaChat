-- ChaChaChat: profile pictures. Paste into Supabase -> SQL Editor -> New query -> Run. Safe to run twice.
alter table public.profiles add column if not exists avatar text;

alter table public.profiles drop constraint if exists profiles_avatar_size;
alter table public.profiles add constraint profiles_avatar_size
  check (avatar is null or (length(avatar) < 150000 and avatar like 'data:image/jpeg;base64,%'));

grant select, insert, update on public.profiles to authenticated;
notify pgrst, 'reload schema';
