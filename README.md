# اكتبلي · Ektebli

Offline voice typing for Android, on [TinyASR](https://github.com/dkaraush/tinyasr), Telegram's open speech model.

- **Voice notes**: speak, go on later, edit, tag, pin, search; keep the recording and listen while the words follow; share as text, Word or PDF.
- **Transcription**: any audio or video file (audiobooks too) to text, with SRT or VTT subtitles. Pick a file, or share one to Ektebli from another app.
- **Keyboard** for any app: letters in five languages with suggestions, correction and swipe typing; a control panel (arrows, select, cut, copy, paste, undo); number pad; the last 50 copied texts, with pins; emoji; text shortcuts; next-word suggestions; Arabic from Latin letters (3amel → عامل); emoji search in Arabic and English; passwords from your password manager; spoken commands ("new line", «علامة استفهام»); one-handed and floating modes, key size, own colours or picture; ready messages; sums, dates and codes in the bar; text tools (tashkeel, digits, lines, capitals); a row of computer keys; a bar you arrange; a spell checker for Android; and voice typing.
- **Backup**: everything in one file, restored on another phone.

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

Apache License 2.0 (`LICENSE`), except the parts listed in `NOTICE`; the keyboard word lists are CC BY-SA 4.0. Speech recognition: [TinyASR](https://github.com/dkaraush/tinyasr) and its models (Apache 2.0 since 29 December 2026). Speech detection: Silero VAD (MIT). Tashkeel: [libtashkeel](https://github.com/mush42/libtashkeel) (MIT), its network rewritten in Rust. Keyboard word lists: [FrequencyWords](https://github.com/hermitdave/FrequencyWords) (CC BY-SA 4.0), changed by `scripts/build-dicts.mjs`; Egyptian words and which word follows which: [Egyptian Arabic-English Parallel Corpus](https://huggingface.co/datasets/Mo-Abdalkader/Egyptian-Arabic-English-Parallel-Corpus) by Mohamed Abdalkader (CC BY 4.0) and [Tatoeba](https://tatoeba.org) (CC BY 2.0 FR), both reduced to counts; emoji names: Unicode CLDR (Unicode License); words never suggested: LDNOOBW (CC BY 4.0). Font: IBM Plex Sans Arabic (OFL). Key icons: Material Icons (Apache 2.0).
