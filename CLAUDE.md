# Ektebli (اكتبلي)

Category M3: Capacitor 9 + TypeScript/Vite UI, native Kotlin for everything that listens, Rust (tinyasr) for recognition. The voice keyboard is fully native: it runs inside other apps, without a WebView.

- `native/`: Rust. `lib.rs` turns tinyasr events into text (`Live`, `Recording`), `android.rs` is JNI. `vendor/tinyasr` is upstream commit 39021c5, unmodified source; don't edit it.
- `android/app/src/main/java/com/sanabelapps/ektebli/`: `asr/` (engine, microphone, file decoder), `Work.kt` (recording and transcription services), `VoiceKeyboard.kt`, `Notes.kt` (notes are files, not SQLite: a book's text is larger than a cursor window), `EktebliPlugin.kt` (bridge; types in `src/native.ts`).
- `src/`: the UI, no framework. `demo.ts` stands in for the phone in a browser.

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
