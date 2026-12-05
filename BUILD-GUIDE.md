# ChaChaChat – Android (Stage 2)

Capacitor 8 wrapper around your unchanged `index.html`. Package name: **`app.doodle.messenger`**
(never change it: a new package name = a new app with an empty key store).

## 0. Run the profile-picture SQL once (required for profile pictures)
Supabase -> SQL Editor -> New query -> paste `supabase_avatar.sql` -> Run.
Profile pictures are small (256px) and visible to every signed-in user, like usernames. They are NOT end-to-end encrypted; chats, photos and voice notes still are.

## 1a. Supabase values (already filled in)
Open `www/config.js` and fill in:

    window.DOODLE_CONFIG = { url: "https://xxxx.supabase.co", key: "sb_publishable_..." };

Use the **Project URL** and the **Publishable key** only. Never the secret / service_role key.
Leave both empty and the app shows the old "connect your server" screen.
(No Node installed? Edit `android/app/src/main/assets/public/config.js` instead; same content.)

## 1. Build with GitHub Actions (no installs on your PC)
1. Create a **private** repository on github.com.
2. Upload this whole folder (not the zip). Easiest with Git:
       git init && git add -A && git commit -m "doodle" && git branch -M main
       git remote add origin https://github.com/YOU/doodle.git && git push -u origin main
   The hidden `.github` folder must go up too (the browser uploader often skips it; Git or GitHub Desktop don't).
3. Repo -> **Actions** tab -> "Build Android APK" -> it runs on every push (or press *Run workflow*).
4. When it is green (about 5-8 min), open the run -> **Artifacts** -> download `Doodle-Messenger-APK`, unzip, you get `app-debug.apk`.

## 2. Build with Android Studio on Windows
1. Install Android Studio (current stable). It bundles the JDK 21 that Capacitor 8 needs.
2. **File -> Open** and choose the **`android`** folder inside this project (not the project root).
3. Let Gradle sync (first time it downloads Gradle 8.14.3 and asks to install Android SDK Platform 36: accept).
4. **Build -> Build Bundle(s) / APK(s) -> Build APK(s)**, then click *locate* in the popup.
   Output: `android\app\build\outputs\apk\debug\app-debug.apk`
   Or in a terminal inside `android`:  `gradlew.bat assembleDebug`

The zip already contains the synced web files and the four native Capacitor modules in `node_modules`,
so this route needs **no Node.js**. If you change anything in `www/`, install Node 22+, run `npm ci` then `npx cap sync android`.

## 3. Install on the phone
Copy `app-debug.apk` to the phone (USB, Drive, Telegram "saved messages"...), open it, allow
"install unknown apps" for the app you opened it from.

## 4. Keeping the secret key safe across updates
- Every build is signed with the same committed keystore `android/app/doodle-debug.keystore`.
  So a new APK installs **over** the old one and Android keeps the app data (your key).
  Without this, GitHub and your PC would each sign with a different random debug key and Android
  would refuse the update; the only way forward would be uninstalling = key lost.
- Before each new build raise `versionCode` (and `versionName`) in `android/app/build.gradle`.
- Never uninstall, never "Clear storage", never change the package name.
- A second copy of the key and login session is mirrored into Android Preferences and restored automatically
  if the WebView storage is ever emptied. Same sandbox, same protection as the original.
- Cloud/device backup is switched **off** (`allowBackup=false`) so the key never lands in a Google backup.
  The flip side: a new phone starts with a new identity (same as Signal without a backup).
- The keystore password is the public default (`android`): fine for personal sideloading. If you ever publish
  on Google Play you need a separate private release key.

## 5. Phone test list (2 minutes)
- [ ] Opens straight to "pick a username" (or setup screen if config.js is empty). Airplane mode: UI + font still load.
- [ ] Mic button -> Android asks for microphone -> record -> send -> plays back.
- [ ] Photo button -> gallery opens -> photo sends.
- [ ] Camera button -> Android asks for camera -> take photo -> it sends.
- [ ] Settings (gear or your picture) -> choose / take photo -> picture shows next to your name, in the chat list, and on your friend's phone.
- [ ] Status bar is white with dark icons; keyboard pushes the message box up.
- [ ] Back: closes photo/popup -> chat -> chat list -> leaves the app.
- [ ] Send a message, install a rebuilt APK over the app, old messages still open.

## Not in this stage
Push notifications (Firebase + Supabase Edge Function). The Gradle file already applies the Google
services plugin automatically as soon as a `google-services.json` is placed in `android/app/`.
