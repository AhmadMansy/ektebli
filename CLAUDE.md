# Ektebli (اكتبلي)

Category M3: Capacitor 9 + TypeScript/Vite UI, native Kotlin for everything that listens, Rust (tinyasr) for recognition. The keyboard is fully native: it runs inside other apps, without a WebView.

- `native/`: Rust. `lib.rs` turns tinyasr events into text (`Live`, `Recording`), `android.rs` is JNI. `vendor/tinyasr` is upstream commit 39021c5, unmodified source; don't edit it.
- `android/app/src/main/java/com/sanabelapps/ektebli/`: `asr/` (engine, microphone, file decoder), `Work.kt` (recording and transcription services), `VoiceKeyboard.kt` (the whole keyboard; never rename the class, phones would lose it) and `kb/` (key view, layouts, panels, words, swipe, clipboard), `Notes.kt` (notes are files, not SQLite: a book's text is larger than a cursor window), `EktebliPlugin.kt` (bridge; types in `src/native.ts`).
- `src/`: the UI, no framework. `demo.ts` stands in for the phone in a browser.

Keyboard
- It runs in its own process (`:keyboard`): in the app's process, reading a field of our own web page deadlocks for 2 s. So settings go through `Prefs`, which reloads what the other process wrote.
- Typed text is committed directly and the word at the cursor is read back; only voice uses composing text.
- The layout copies the ASUS ZenUI keyboard (Ahmed's old one, from screenshots): key order, held keys, symbols, numpad, control cross, bar order, "classic" theme. Ask before moving keys.
- Slide left from delete: words get selected, back restores, lifting deletes. So a tap on delete acts on release.
- Swipe over space: cursor (Ahmed needs it), or language if the "cursor" switch is off. Arabic letter orders: ASUS (default), Android, wide. Hold 1@#: voice.
- Arabic is suggested, never auto-corrected. Passwords: no suggestions, learning, or clipboard.
- `assets/kb/*.txt` are committed; `node scripts/build-dicts.mjs` remakes them. Egyptian words: `scripts/egyptian.txt`.
- `adb shell am force-stop` or a reinstall switches the emulator back to Gboard: `adb shell ime set com.sanabelapps.ektebli/.VoiceKeyboard`.

Rules
- No INTERNET permission, ever; `scripts/check-apk.mjs` enforces it. No telemetry.
- One language per recognition (a TinyASR limit). Files detect it; live speech uses the chosen one.
- Every string in Arabic (Egyptian) and English: `src/i18n.ts`, `res/values`, `res/values-ar`.
- Models in the APK end in `.z`, not `.gz`: Android's build tools unpack `.gz` assets.
- Start `TranscribeService` with the platform `startForeground`: `ServiceCompat` drops the `mediaProcessing` type and Android 15+ crashes.

Test
- `pnpm test`, `pnpm smoke`, `cargo test --release --lib` (in `native/`), `./gradlew testDebugUnitTest`.
- Emulator without a microphone: debug builds read `files/fake-mic.raw` (16 kHz s16 mono) instead.
- Accuracy on the desktop: `cargo run --release --example transcribe`.

Release: signed with this PC's debug key (sideload only). Play needs an upload key and the models in an install-time asset pack.
