-- ChaChaChat: "delete for everyone" (run once in Supabase -> SQL Editor)
-- Only the sender can delete their own message, and only files in their own folder.
grant delete on public.messages to authenticated;

drop policy if exists "sender deletes own" on public.messages;
create policy "sender deletes own" on public.messages
  for delete to authenticated using (sender = auth.uid());

drop policy if exists "delete own media" on storage.objects;
create policy "delete own media" on storage.objects
  for delete to authenticated
  using (bucket_id = 'media' and (storage.foldername(name))[1] = auth.uid()::text);
