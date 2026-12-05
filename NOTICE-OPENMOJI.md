# Emoji artwork

ChaChaChat draws emojis with the **OpenMoji** colour font (COLR v0 build, release 17.0.0), by the HfG Schwäbisch Gmünd and
contributors, https://openmoji.org, licensed **CC BY-SA 4.0** (https://creativecommons.org/licenses/by-sa/4.0/).

The font is not stored in this repository: the GitHub Actions build downloads it from the official OpenMoji release into
`www/fonts/openmoji-color.woff2` (see `.github/workflows/build-apk.yml`). It is used unmodified and only for emoji code points
(see the last `@font-face` in `www/fonts/patrick-hand.css`). For a local Android Studio build, download
`openmoji-font.zip` from the OpenMoji 17.0.0 release and put `OpenMoji-color-glyf_colr_0.woff2` there under that name;
without it the app still works and just uses the phone's own emojis.
If you publish the app, keep this credit and keep the emoji font under the same licence.
