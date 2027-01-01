<p align="center"><img src="store/icon.png" width="112" alt=""></p>

<h1 align="center">Ektebli · اكتبلي</h1>

<p align="center"><b>You talk, it writes. Offline voice typing, transcription and a full Arabic keyboard for Android.</b><br>
تكلّم، وهو يكتب. كتابة بالصوت وتفريغ للتسجيلات ولوحة مفاتيح عربية كاملة، بدون إنترنت.</p>

<p align="center">
<a href="https://play.google.com/store/apps/details?id=com.sanabelapps.ektebli"><b>Get it on Google Play</b></a> ·
<a href="https://sanabelapps.com/en/opensource/ektebli/">Website</a> ·
<a href="https://sanabelapps.com/opensource/ektebli/">الموقع</a> ·
<a href="#بالعربية">بالعربية</a>
</p>

<p align="center"><a href="https://sanabelapps.com/en/opensource/ektebli/"><img src="store/promo/poster.jpg" width="360" alt="A frame of the film: Arabic speech becoming text in the keyboard, in flight mode"></a><br>
<a href="https://sanabelapps.com/en/opensource/ektebli/">Watch the film (80 seconds, in Arabic)</a></p>

The app has **no internet permission**. Speech becomes text on the phone, with [TinyASR](https://github.com/dkaraush/tinyasr), Telegram's open speech model. No account, no ads, no tracking.

## What it does

**Voice notes.** Words appear as you speak. Go on later, edit, tag, pin and search; keep the recording and listen while the text follows; share as text, Word or PDF.

**Files to text.** Any audio or video file, audiobooks too. Pick a file, or share a voice message to Ektebli from another app. Save as text, Word, PDF, or SRT and VTT subtitles.

**A keyboard for every app**

| | |
|---|---|
| Voice | Type by speaking, with spoken commands: "new line", «علامة استفهام» |
| Typing | Suggestions, next words, swipe typing, text shortcuts, a spell checker for other apps |
| Arabic and English | 3amel → عامل and بروجكت → project, without switching. Arabic is suggested, never auto-corrected |
| Sums | Type 100+150 and the answer waits in the bar, as do dates and codes you receive |
| Editing | Slide from delete to remove words, slide back to restore them; undo and redo; a pad to move, select, cut, copy and paste |
| Space bar | Slide to move the cursor, flick to change the language |
| Layouts | 12 Arabic letter orders: Windows, iPhone, Samsung and Google's, 12 keys, phonetic, alphabetical and more; a number pad; a row of computer keys |
| Looks | 12 themes, your own colours or picture; key size; one-handed, floating or split |
| Copied texts | The last 50, with search and pins |
| Text tools | Tashkeel on and off, digits, line joining, capitals |
| Ready messages | With the time, the day, and Hijri or Gregorian dates filled in |
| Emoji | Searched in Arabic and English |
| Privacy | Nothing is remembered in password fields or private tabs; password managers work in the bar |

**Backup.** Everything in one file, restored on another phone.

Speech: Arabic (Egyptian too), English, Spanish, Italian and Portuguese, one language per recording. It can get words wrong, especially with noise. Needs Android 8 or later on a 64-bit ARM phone.

<p align="center">
<img src="store/graphics/en-US/phoneScreenshots/1-record.png" width="24%" alt="Recording a voice note">
<img src="store/graphics/en-US/phoneScreenshots/2-file.png" width="24%" alt="Turning a file into text">
<img src="store/graphics/en-US/phoneScreenshots/3-keyboard.png" width="24%" alt="The keyboard">
<img src="store/graphics/en-US/phoneScreenshots/5-layouts.png" width="24%" alt="Choosing the Arabic letter order">
</p>

<div dir="rtl">

## بالعربية

تكلّم، واكتبلي يكتب. كل شيء يعمل على هاتفك، وليس للتطبيق إذن الإنترنت، فلا يستطيع إرسال ما تقوله أو تكتبه. لا حساب ولا إعلانات ولا تتبّع.

- **ملاحظات بالصوت:** تظهر الكلمات وأنت تتكلم. أكملها لاحقًا، وصنّفها وابحث فيها، واسمع التسجيل والنص يتابعه.
- **تفريغ الصوت والفيديو:** أي ملف مهما طال، أو رسالة صوتية تشاركها من تطبيق آخر. واحفظ النتيجة نصًا أو ملف Word أو PDF أو ترجمة مصاحبة.
- **لوحة مفاتيح كاملة:** كتابة بالصوت وبالسحب، واقتراحات، و12 ترتيبًا للحروف العربية، و12 شكلًا، وحساب وأنت تكتب، وحذف بالسحب مع التراجع، وسجل للنسخ، وتشكيل، وبحث في الإيموجي، ورسائل جاهزة.

[حمّله مجانًا من Google Play](https://play.google.com/store/apps/details?id=com.sanabelapps.ektebli) · [شاهد الفيديو وكل المزايا](https://sanabelapps.com/opensource/ektebli/)

</div>

## How it is made

- `native/`: Rust. Speech recognition (TinyASR), and the tashkeel network.
- `android/`: Kotlin. The keyboard, the microphone, files and notes. The keyboard is fully native, without a WebView.
- `src/`: TypeScript, no framework. The app's own screens, in Capacitor.
- `store/promo/`: the film, drawn in a canvas from the keyboard's own layouts and colours, its sounds made in Python.

Ideas, bug reports and pull requests are welcome, in Arabic or English.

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
