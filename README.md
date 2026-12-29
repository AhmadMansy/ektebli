# اكتبلي · Ektebli

Offline voice typing for Android, on [TinyASR](https://github.com/dkaraush/tinyasr), Telegram's open speech model.

- **Voice notes**: speak, edit, search, share.
- **Transcription**: any audio or video file (audiobooks too) to text, TXT or SRT subtitles. Pick a file, or share one to Ektebli from another app.
- **Keyboard** for any app: letters in five languages with suggestions, correction and swipe typing; a control panel (arrows, select, cut, copy, paste, undo); number pad; the last 50 copied texts, with pins; emoji; text shortcuts; next-word suggestions; Arabic from Latin letters (3amel → عامل); emoji search in Arabic and English; passwords from your password manager; spoken commands ("new line", «علامة استفهام»); one-handed mode, height and themes; and voice typing.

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

GPL-3.0-or-later (`LICENSE`), because TinyASR and its models are GPL-3.0: whoever gets the app must be able to get this source. Speech detection: Silero VAD (MIT). Keyboard word lists: [FrequencyWords](https://github.com/hermitdave/FrequencyWords) (CC BY-SA 4.0), changed by `scripts/build-dicts.mjs`; Egyptian words and which word follows which: [Egyptian Arabic-English Parallel Corpus](https://huggingface.co/datasets/Mo-Abdalkader/Egyptian-Arabic-English-Parallel-Corpus) by Mohamed Abdalkader (CC BY 4.0) and [Tatoeba](https://tatoeba.org) (CC BY 2.0 FR), both reduced to counts; emoji names: Unicode CLDR (Unicode License); words never suggested: LDNOOBW (CC BY 4.0). Font: IBM Plex Sans Arabic (OFL). Key icons: Material Icons (Apache 2.0).
