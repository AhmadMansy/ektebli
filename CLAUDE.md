# Ektebli (اكتبلي)

Category M3: Capacitor 9 + TypeScript/Vite UI, native Kotlin for everything that listens, Rust (tinyasr) for recognition. The keyboard is fully native: it runs inside other apps, without a WebView.

- `native/`: Rust. `lib.rs` turns tinyasr events into text (`Live`, `Recording`), `android.rs` is JNI. `vendor/tinyasr` is upstream commit 39021c5, unmodified source; don't edit it.
- `android/app/src/main/java/com/sanabelapps/ektebli/`: `asr/` (engine, microphone, file decoder), `Work.kt` (recording and transcription services), `VoiceKeyboard.kt` (the keyboard service: keys, panels, clipboard; never rename the class, phones would lose it), `Typing.kt` (words: suggestions, corrections, learning), `Speaking.kt` (voice and spoken commands), `Desk.kt` (`Field`: what the app says about the field), `Autofill.kt` (password managers in the bar) and `kb/` (key view, layouts, panels, words, swipe, copied texts; `Suggest`, `Sounds` and `Spoken` know nothing of Android), `Notes.kt` (notes are files, not SQLite: a book's text is larger than a cursor window), `EktebliPlugin.kt` (bridge; types in `src/native.ts`).
- `src/`: the UI, no framework. `demo.ts` stands in for the phone in a browser.

Keyboard
- It runs in its own process (`:keyboard`): in the app's process, reading a field of our own web page deadlocks for 2 s. So settings go through `Prefs`, which reloads what the other process wrote.
- Typed text is committed directly and the word at the cursor is read back; only voice uses composing text.
- The layout copies the ASUS ZenUI keyboard (Ahmed's old one, from screenshots): key order, held keys, symbols, numpad, control cross, bar order, "classic" theme. Ask before moving keys.
- Slide left from delete: words get selected, back restores, lifting deletes. So a tap on delete acts on release.
- Swipe over space: cursor (Ahmed needs it), or language if the "cursor" switch is off. Hold space, then lift: next language. Arabic letter orders (`Layouts.ARABIC_ROWS`, chosen in the app with pictures drawn from the same data): ektebli (default: Windows with only د moved), windows, asus and tablet (ZenUI 2018), wide, android, invented. Hold 1@#: voice.
- Arabic is suggested, never auto-corrected. So are Franco (3amel → عامل), English in Arabic letters (بروجكت → project) and hamza. Passwords: no suggestions, learning, or clipboard. Private tabs (`Field.forgetful`): nothing typed, copied or picked is remembered; everything that saves must ask it.
- Holding a suggestion hides it for good (`Prefs.hidden`), with an undo in the bar and a list in the settings.
- `assets/kb/*.txt` are committed; `node scripts/build-dicts.mjs` remakes them. Egyptian words and next-word pairs come from an open corpus; what it lacks goes in `scripts/egyptian.txt`.
- `adb shell am force-stop` or a reinstall switches the emulator back to Gboard: `adb shell ime set com.sanabelapps.ektebli/.VoiceKeyboard`.

Rules
- No INTERNET permission, ever; `scripts/check-apk.mjs` enforces it. No telemetry.
- One language per recognition (a TinyASR limit). Files detect it; live speech uses the chosen one.
- Every string in Arabic (Egyptian) and English: `src/i18n.ts`, `res/values`, `res/values-ar`.
- Models in the APK end in `.z`, not `.gz`: Android's build tools unpack `.gz` assets.
- Start `TranscribeService` with the platform `startForeground`: `ServiceCompat` drops the `mediaProcessing` type and Android 15+ crashes.

Test
- `pnpm test`, `pnpm smoke`, `cargo test --release --lib` (in `native/`), `./gradlew testDebugUnitTest`.
- `./gradlew connectedDebugAndroidTest`: fingers on the real keyboard (`TypingTest`), about 1.5 min. Emulator only: it empties learned words and copied texts, and refuses to run on a phone.
- Emulator without a microphone: debug builds read `files/fake-mic.raw` (16 kHz s16 mono) instead.
- Accuracy on the desktop: `cargo run --release --example transcribe`.

Release: `assembleRelease` is signed with this PC's debug key (installed by hand). For Google Play: `./gradlew bundleRelease -Pplay`, signed with the upload key in `Desktop/key stores/ektebli-key` (never in git). The app is about 74 MB; Play allows 500 MB, so no asset pack. The two signatures differ: going from one to the other means uninstalling, which deletes the notes.
