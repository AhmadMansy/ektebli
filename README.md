# اكتبلي · Ektebli

Offline voice typing for Android, on [TinyASR](https://github.com/dkaraush/tinyasr), Telegram's open speech model.

- **Voice notes**: speak, edit, search, share.
- **Transcription**: any audio or video file (audiobooks too) to text, TXT or SRT subtitles. Pick a file, or share one to Ektebli from another app.
- **Voice keyboard**: speak into any text field of any app.

Arabic (Egyptian too), English, Spanish, Italian and Portuguese. The app has no internet permission: nothing leaves the phone. Needs Android 8+ on a 64-bit ARM phone.

## Build

Needs Node 24, pnpm, JDK 21, Rust with the `aarch64-linux-android` target (and `x86_64-linux-android` for the emulator), and the Android SDK with an NDK.

```sh
pnpm install
pnpm models                 # download the speech models (70 MB)
pnpm native                 # build the Rust engine; add --emulator for x86_64 debug builds
pnpm cap:sync               # build the web UI into the Android project
cd android && ./gradlew assembleRelease
node ../scripts/check-apk.mjs
```

`pnpm dev` runs the UI in a browser with made-up data (`src/demo.ts`).

## Licence

GPL-3.0-or-later (`LICENSE`), because TinyASR and its models are GPL-3.0: whoever gets the app must be able to get this source. Speech detection: Silero VAD (MIT). Font: IBM Plex Sans Arabic (OFL). Key icons: Material Icons (Apache 2.0).
