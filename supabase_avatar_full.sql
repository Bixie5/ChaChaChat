
-- ChaChaChat: full-size profile pictures
-- Safe to run twice.

create table if not exists public.profile_pics (
  user_id     uuid primary key references public.profiles(id) on delete cascade,
  "full"      text not null check (
    length("full") < 400000
    and "full" like 'data:image/jpeg;base64,%'
  ),
  updated_at  timestamptz not null default now()
);

alter table public.profile_pics enable row level security;

grant select, insert, update, delete
on public.profile_pics to authenticated;

drop policy if exists "pics readable" on public.profile_pics;
create policy "pics readable"
on public.profile_pics for select
to authenticated using (true);

drop policy if exists "pics insert own" on public.profile_pics;
create policy "pics insert own"
on public.profile_pics for insert
to authenticated with check (user_id = auth.uid());

drop policy if exists "pics update own" on public.profile_pics;
create policy "pics update own"
on public.profile_pics for update
to authenticated
using (user_id = auth.uid())
with check (user_id = auth.uid());

drop policy if exists "pics delete own" on public.profile_pics;
create policy "pics delete own"
on public.profile_pics for delete
to authenticated using (user_id = auth.uid());

notify pgrst, 'reload schema';
