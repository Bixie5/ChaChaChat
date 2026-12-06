-- ChaChaChat: decline a call straight from the notification (run once in Supabase -> SQL Editor). Safe to run twice.
grant update (status, ended_at) on public.calls to service_role;
