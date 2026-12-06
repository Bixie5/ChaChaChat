-- ChaChaChat: edit messages + reactions. Supabase -> SQL Editor -> New query -> Run. Safe to run twice.
alter table public.messages add column if not exists edited_at       timestamptz;
alter table public.messages add column if not exists react_sender    text;   -- encrypted reaction of the sender    ("iv.ciphertext")
alter table public.messages add column if not exists react_recipient text;   -- encrypted reaction of the recipient

-- sender: rewrite own text + own reaction.  recipient: receipts + own reaction (the trigger below polices who touches what)
grant update (iv, ciphertext, react_sender, react_recipient) on public.messages to authenticated;

drop policy if exists "sender edits own" on public.messages;
create policy "sender edits own" on public.messages
  for update to authenticated using (sender = auth.uid()) with check (sender = auth.uid());

create or replace function public.guard_message_update() returns trigger
language plpgsql as $$
begin
  if auth.uid() is null then return new; end if;            -- dashboard / service role
  if new.sender is distinct from old.sender or new.recipient is distinct from old.recipient
     or new.created_at is distinct from old.created_at or new.id is distinct from old.id then
    raise exception 'sender, recipient and time cannot change';
  end if;
  if auth.uid() = old.sender then
    if new.delivered_at is distinct from old.delivered_at or new.read_at is distinct from old.read_at then
      raise exception 'only the recipient can mark a message delivered or read';
    end if;
    if new.react_recipient is distinct from old.react_recipient then
      raise exception 'you can only change your own reaction';
    end if;
    if new.ciphertext is distinct from old.ciphertext or new.iv is distinct from old.iv then
      if now() - old.created_at > interval '15 minutes' then
        raise exception 'edit window is over (15 minutes)';
      end if;
      new.edited_at := now();
    end if;
  elsif auth.uid() = old.recipient then
    if new.iv is distinct from old.iv or new.ciphertext is distinct from old.ciphertext
       or new.edited_at is distinct from old.edited_at or new.react_sender is distinct from old.react_sender then
      raise exception 'recipients can only mark messages read or change their own reaction';
    end if;
  end if;
  return new;
end $$;

drop trigger if exists guard_message_update on public.messages;
create trigger guard_message_update before update on public.messages
  for each row execute function public.guard_message_update();
notify pgrst, 'reload schema';
