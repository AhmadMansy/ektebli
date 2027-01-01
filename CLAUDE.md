# Ektebli (اكتبلي)

Category M3: Capacitor 9 + TypeScript/Vite UI, native Kotlin for everything that listens, Rust (tinyasr) for recognition. The keyboard is fully native: it runs inside other apps, without a WebView.

- `native/`: Rust. `lib.rs` turns tinyasr events into text (`Live`, `Recording`), `android.rs` is JNI, `tashkeel.rs` is a hand port of libtashkeel's network (weights from `native/tashkeel/convert.py`; `TASHKEEL_CHECK` compares it with the original). `vendor/tinyasr` is upstream commit c2e03f2 (Apache 2.0; the same code as 39021c5, which was GPL), unmodified source; don't edit it.
- `android/app/src/main/java/com/sanabelapps/ektebli/`: `asr/` (engine, microphone, file decoder), `Work.kt` (recording and transcription services), `VoiceKeyboard.kt` (the keyboard service: keys, panels, clipboard; never rename the class, phones would lose it), `Typing.kt` (words: suggestions, corrections, learning), `Speaking.kt` (voice and spoken commands), `Desk.kt` (`Field`: what the app says about the field), `Autofill.kt` (password managers in the bar) and `kb/` (key view, layouts, panels, words, swipe, copied texts; `Suggest`, `Sounds` and `Spoken` know nothing of Android), `SpellCheck.kt` (Android's spell checker, same words), `Export.kt` (Word, PDF), `Backup.kt`, `Player.kt`, `Notes.kt` (notes are files, not SQLite: a book's text is larger than a cursor window), `EktebliPlugin.kt` (bridge; types in `src/native.ts`).
- `src/`: the UI, no framework, a file for each screen (`home`, `note`, `record`, `transcribe`, `keyboard`, `settings`); `ui.ts` has the shared parts, `demo.ts` stands in for the phone in a browser.
- `nav.ts` keeps its own trail of screens. "Back" (the arrow and Android's) goes through `up()`; never `history.back()`. On the home page Android's back closes the app.
- App theme: `data-theme` on `<html>` with rules in `styles.css`, not an inline `color-scheme` (the build rewrites `light-dark()`); `Prefs.look` + `MainActivity.night()` for the strips behind the system bars.

Keyboard
- It runs in its own process (`:keyboard`): in the app's process, reading a field of our own web page deadlocks for 2 s. So settings go through `Prefs`, which reloads what the other process wrote.
- Typed text is committed directly and the word at the cursor is read back; only voice uses composing text.
- The layout copies the ASUS ZenUI keyboard (Ahmed's old one, from screenshots): key order, held keys, symbols, numpad, control cross, bar order, and the "classic" theme (a choice; the default is "auto", like the phone). Ask before moving keys.
- Slide left from delete: words get selected, back restores, lifting deletes. So a tap on delete acts on release.
- Swipe over space: cursor (Ahmed needs it); a flick (`FLICK` ms, `FAR` dp, `KeyboardView`) changes the language, and any swipe does if the "cursor" switch is off. Hold space, then lift: next language. Arabic letter orders (`Layouts.ARABIC_ROWS`, chosen in the app with pictures drawn from the same data): ektebli (default: Windows with only د moved), windows, asus (ZenUI 2018 on phones; shown as "Classic phone"), android (Google's and Samsung's, which are the same), iphone (iOS "Arabic - Standard"), wide, phonetic (the Mac's published order plus the letters it hides), azerty (Windows' Arabic 102 AZERTY), alphabet (from the right), tablet (ZenUI on tablets; shown as "Big screen", never as ASUS), keypad (12 keys), invented.
- The layouts are also in the keyboard's own menu, as pictures (`Panels.layouts`); choosing one of another language changes the language.
- 12 keys (`kb/Taps.kt`, also for Latin letters: `Prefs.keypad`): one tap a letter, the word list guesses, `Typing.guess` rewrites the word in the field at each tap, delete takes back a tap. Passwords, addresses and the emoji and clipboard searches get the ordinary letters. "split" only works from 600 dp wide (`roomy()`).
- Hold 1@#: voice.
- Arabic is suggested, never auto-corrected. So are Franco (3amel → عامل), English in Arabic letters (بروجكت → project) and hamza. Passwords: no suggestions, learning, or clipboard. Private tabs (`Field.forgetful`): nothing typed, copied or picked is remembered; everything that saves must ask it.
- Arabic shown on the keyboard goes through `aloud()` (`kb/Aloud.kt`): on an English phone, TalkBack is silent on Arabic that is not marked as Arabic.
- Holding a suggestion hides it for good (`Prefs.hidden`), with an undo in the bar and a list in the settings.
- `assets/kb/*.txt` are committed; `node scripts/build-dicts.mjs` remakes them. Egyptian words and next-word pairs come from an open corpus; what it lacks goes in `scripts/egyptian.txt`.
- `adb shell am force-stop` or a reinstall switches the emulator back to Gboard: `adb shell ime set com.sanabelapps.ektebli/.VoiceKeyboard`.

- Bar, themes, ready messages, names for speech, floating place: all in `Prefs`. New switches go in `Prefs.SWITCHES`; anything that changes the look goes in `looks()`.
- A backup restored by the app reaches the keyboard's process through `keyboard/pins-in.json` and `words-in.tsv`: the keyboard holds those lists in memory and would overwrite them.
- Recordings are ADTS AAC, appended to when a note goes on. Exact zeros from the microphone mean Android muted us for another app (`Dictation`). `setPrivacySensitive(true)` is what lets us hear while the screen is recorded; `adb shell dumpsys audio` shows who is `silenced`.
- A backup carries the sound of chosen files too (`source` is only an address on this phone). A restored note is prepared in `notes-coming/` and then moved over ours; `Notes.finishRestore` completes one that was cut off.
- Deleting a note only marks it; `Notes.purge` deletes it a minute later.

Rules
- The version number stays as it is until Ahmed says to raise it. `versionCode` only goes up (0.1.0 came after 0.9.0).
- Apache 2.0: no GPL code. After adding a library: `NOTICE` and `node scripts/licences.mjs`.
- No INTERNET permission, ever; `scripts/check-apk.mjs` enforces it. No telemetry.
- One language per recognition (a TinyASR limit). Files detect it; live speech uses the chosen one.
- Every string in Arabic (simple modern فصحى, not Egyptian; the name اكتبلي stays) and English: `src/i18n.ts`, `res/values`, `res/values-ar`. The Egyptian texts wait in `src/egyptian.ts` and `android/egyptian/strings.xml`, outside the app, to be offered as a choice later; not in `values-ar-rEG`, which Egyptian phones would show by themselves.
- Models in the APK end in `.z`, not `.gz`: Android's build tools unpack `.gz` assets.
- Start `TranscribeService` with the platform `startForeground`: `ServiceCompat` drops the `mediaProcessing` type and Android 15+ crashes.

Test
- `pnpm test`, `pnpm smoke`, `cargo test --release --lib` (in `native/`), `./gradlew testDebugUnitTest`.
- Fingers on the real keyboard (`TypingTest`, `FeaturesTest`), about 2.5 min: `./gradlew assembleDebug assembleDebugAndroidTest`, then `adb -s emulator-5554 install -r -g` both and `adb -s emulator-5554 shell am instrument -w com.sanabelapps.ektebli.test/androidx.test.runner.AndroidJUnitRunner`. Never `connectedDebugAndroidTest` with a phone plugged in: Gradle installs on every device and uninstalls afterwards, which deletes the notes.
- Emulator without a microphone: debug builds read `files/fake-mic.raw` (16 kHz s16 mono) instead.
- Accuracy on the desktop: `cargo run --release --example transcribe`.

Store: releases go through `sanabel-release` (recipe `sanabel-release.json`); steps in `store/play-console.md`, texts in `store/listing.md`, pictures from `node scripts/store-shots.mjs`. The film: `store/promo` (`film.js` scenes and sound cues, `kb.js` the keyboard as in `Layouts.kt` and `Skin.kt`; `sheet.mjs` shows moments, `render.mjs` writes frames, `sound.py` mixes; then ffmpeg at 60 fps; `LONG=1` and `#long`: the slower film that waits for the narrator, `voice/*.mp3` through `lines.py`). The site plays a smaller copy at `public/video/ektebli.mp4`.

Release: `assembleRelease` is signed with this PC's debug key (installed by hand). For Google Play: `./gradlew bundleRelease -Pplay`, signed with the upload key in `Desktop/key stores/ektebli-key` (never in git). The app is about 74 MB; Play allows 500 MB, so no asset pack. The two signatures differ: going from one to the other means uninstalling, which deletes the notes.
