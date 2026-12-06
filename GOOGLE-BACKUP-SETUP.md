# ChaChaChat – Google Drive backup setup (one time, ~10 min, free)

Backups go to a **hidden app folder** in your Google Drive. Only ChaChaChat can open it
(you won't see it in the Drive app). No server or key goes into the app code.

1. Open **console.cloud.google.com** and sign in with the Google account you want to use.
2. Top bar → project picker → **New project** → name it `chachachat` → **Create** → make sure it's selected.
3. Left menu → **APIs & Services → Library** → search **Google Drive API** → **Enable**.
4. **APIs & Services → OAuth consent screen** (may be called *Google Auth Platform*) → **Get started**
   - App name: `ChaChaChat`, support email: yours
   - Audience: **External**
   - Contact email: yours → finish.
5. **Data access** (or *Scopes*) → **Add or remove scopes** → tick
   `.../auth/drive.appdata` ("See, create and delete its own configuration data in your Google Drive") → **Update → Save**.
6. **Audience** → **Test users** → **Add users** → add **your Gmail and your friend's Gmail** (every account that will use backup) → Save.
   (While the app is in "Testing", only these accounts can sign in. That's fine and avoids Google's review.)
7. **Clients** (or *Credentials → Create credentials → OAuth client ID*):
   - Application type: **Android**
   - Package name: `app.doodle.messenger`
   - SHA-1 certificate fingerprint: `CE:B9:85:E9:22:20:4D:02:89:CB:79:DF:B8:22:8F:07:64:D7:38:46`
   - **Create**. (You don't need to copy anything from it.)

Then install the new APK → Settings → **Backup** → **back up now** → pick your Google account → **Allow**.

If sign-in says "access blocked" or "developer error": the test user (step 6) or the SHA-1 (step 7) is missing. Wait ~5 minutes after changes.
