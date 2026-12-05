# ChaChaChat – notifications setup (one time, ~10 min)

Messages are pushed **encrypted**. The phone unlocks them itself and shows the text in the
notification, so Google and Supabase never see it (same idea as Signal).

## A. Firebase (free)
1. Go to **console.firebase.google.com** → *Create a project* → any name (e.g. `chachachat`) → Analytics can be OFF.
2. On the project home, click the **Android** icon (*Add app*).
   - Android package name: **`app.doodle.messenger`** (exactly this)
   - Register app → **Download `google-services.json`** → skip the remaining steps.
3. ⚙️ **Project settings → Service accounts** → **Generate new private key** → downloads a `.json` file.
   Keep it private: it lets anyone send pushes for your project.

Send me **google-services.json**. Don't send the service-account file; you paste it into Supabase yourself (step B3).

## B. Supabase
1. **SQL Editor → New query** → paste all of `supabase_push.sql` → **Run**.
2. **Edge Functions → Deploy a new function → Via Editor**
   - Name: **`push`**
   - Replace the sample code with all of `supabase/functions/push/index.ts` → **Deploy**.
   - Open the function's **Settings** (or Details) → turn **OFF "Verify JWT"** (also called "Enforce JWT verification") → Save.
3. **Edge Functions → Secrets** → add two secrets:
   - `FCM_SERVICE_ACCOUNT` = open the service-account `.json` from A3 in Notepad, copy **everything**, paste it as the value.
   - `PUSH_SECRET` = `8RG71ox_7sVo0b2Pu8TOrheACcSJBYgZ`  (must match the one inside `supabase_push.sql`)

## C. Phone
- Install the new APK **over** the old one (don't uninstall).
- Open it once and tap **Allow** for notifications.
- Ask a friend to message you with the app closed → the notification shows their name and the message.

## If no notification arrives
- Supabase → Edge Functions → `push` → **Logs/Invocations**: no calls → re-run `supabase_push.sql`;
  401 → `PUSH_SECRET` doesn't match or Verify JWT is still on; 500 → `FCM_SERVICE_ACCOUNT` was pasted incompletely.
- Phone: Settings → Apps → ChaChaChat → Notifications ON, Battery → **Unrestricted** (Xiaomi/Oppo/Vivo/Realme: also enable *Autostart*).
