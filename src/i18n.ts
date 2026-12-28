const ar = {
  app: "اكتبلي",
  notes: "ملاحظاتي",
  search: "دوّر في الملاحظات",
  record: "سجّل ملاحظة",
  transcribe: "فرّغ ملف صوتي",
  keyboard: "الكتابة بالصوت",
  settings: "الإعدادات",
  emptyTitle: "اتكلم، وأنا أكتب",
  emptyBody:
    "سجّل ملاحظة بصوتك، أو اختار مقطع صوتي أو كتاب مسموع يتحوّل لنص. كله على موبايلك، من غير إنترنت.",
  noResults: "مفيش ملاحظات فيها الكلام ده.",
  speak: "اتكلم دلوقتي",
  finishing: "بكتب آخر كلام",
  done: "تم",
  nothingHeard: "مسمعتش كلام، فمفيش ملاحظة اتحفظت.",
  recordError: "التسجيل وقف: المايك مش متاح. اقفل أي تطبيق بيستخدمه وجرّب تاني.",
  noMic: "اسمح للتطبيق باستخدام المايك عشان يسمعك.",
  openSettings: "افتح الإعدادات",
  title: "عنوان",
  untitled: "ملاحظة صوتية",
  writeHere: "اكتب هنا",
  share: "مشاركة",
  shareText: "كنص",
  shareTxt: "ملف نصي TXT",
  shareSrt: "ملف ترجمة SRT بالتوقيت",
  copy: "نسخ",
  copied: "اتنسخ",
  delete: "حذف",
  deleteAsk: "تحذف الملاحظة دي؟ مش هتقدر ترجّعها.",
  cancel: "إلغاء",
  stop: "إيقاف",
  back: "رجوع",
  queued: "في الانتظار",
  working: "جارٍ التفريغ",
  stopped: "وقف قبل ما يكمّل",
  "no-audio": "الملف ده مفيهوش صوت.",
  "no-speech": "مفيش كلام مسموع في الملف ده.",
  unreadable: "مقدرتش أقرا الملف ده. جرّب تحوّله لـ MP3 أو M4A.",
  openFailed: "مقدرتش أفتح الملف. احفظه على الموبايل وجرّب تاني.",
  fileLang: "لغة الكلام في الملف",
  auto: "تلقائي",
  chooseFile: "اختار ملف",
  fileHint:
    "أي ملف صوت أو فيديو، مهما كان طويل. وممكن كمان تعمل مشاركة لرسالة صوتية من واتساب أو تيليجرام على اكتبلي.",
  kbIntro: "بدل ما تكتب بإيدك، اتكلم في أي خانة: شات، بحث، إيميل.",
  kb1: "اسمح بالمايك",
  kb2: "فعّل كيبورد اكتبلي",
  kb2note:
    "أندرويد بيعرض تحذير عام مع أي كيبورد. اكتبلي مالوش إذن إنترنت أصلا، فمفيش حاجة بتخرج من موبايلك.",
  kb3: "حوّل للكيبورد وجرّب",
  kb3note:
    "في أي تطبيق: دوس على علامة الكيبورد اللي تحت على طرف الشاشة واختار اكتبلي. زرار الكيبورد جوه اكتبلي بيرجّعك لكيبوردك العادي.",
  allow: "اسمح",
  enable: "فعّل",
  choose: "حوّل",
  tryHere: "جرّب هنا: دوس واتكلم",
  langs: "اللغات اللي بتتكلمها",
  langsNote: "كل تسجيل بيتكتب بلغة واحدة. زرار اللغة في الكيبورد بيبدّل بين اللغات دي.",
  appLang: "لغة التطبيق",
  about: "عن التطبيق",
  aboutText:
    "التعرّف على الكلام بنموذج TinyASR المفتوح من تيليجرام، وبيشتغل كله على موبايلك. اكتبلي برنامج حر برخصة GPL-3.0.",
  version: "إصدار",
};

const en: typeof ar = {
  app: "Ektebli",
  notes: "My notes",
  search: "Search notes",
  record: "Record a note",
  transcribe: "Transcribe a file",
  keyboard: "Voice typing",
  settings: "Settings",
  emptyTitle: "You talk, I write",
  emptyBody:
    "Record a voice note, or pick a recording or audiobook to turn into text. Everything stays on your phone, no internet.",
  noResults: "No notes contain that.",
  speak: "Speak now",
  finishing: "Writing the last words",
  done: "Done",
  nothingHeard: "No speech heard, so no note was saved.",
  recordError:
    "Recording stopped: the microphone isn't available. Close any app using it and try again.",
  noMic: "Allow the microphone so the app can hear you.",
  openSettings: "Open settings",
  title: "Title",
  untitled: "Voice note",
  writeHere: "Write here",
  share: "Share",
  shareText: "As text",
  shareTxt: "Text file (TXT)",
  shareSrt: "Timed subtitles (SRT)",
  copy: "Copy",
  copied: "Copied",
  delete: "Delete",
  deleteAsk: "Delete this note? You can't get it back.",
  cancel: "Cancel",
  stop: "Stop",
  back: "Back",
  queued: "Waiting",
  working: "Transcribing",
  stopped: "Stopped before the end",
  "no-audio": "This file has no sound.",
  "no-speech": "No speech was heard in this file.",
  unreadable: "This file can't be read. Try converting it to MP3 or M4A.",
  openFailed: "The file couldn't be opened. Save it on the phone and try again.",
  fileLang: "Language spoken in the file",
  auto: "Automatic",
  chooseFile: "Choose a file",
  fileHint:
    "Any audio or video file, however long. You can also share a voice message from WhatsApp or Telegram to Ektebli.",
  kbIntro: "Speak instead of typing, in any field: chat, search, email.",
  kb1: "Allow the microphone",
  kb2: "Turn on the Ektebli keyboard",
  kb2note:
    "Android shows a general warning for every keyboard. Ektebli has no internet permission at all, so nothing leaves your phone.",
  kb3: "Switch to it and try",
  kb3note:
    "In any app: tap the keyboard icon at the bottom edge of the screen and choose Ektebli. The keyboard key inside Ektebli takes you back to your usual one.",
  allow: "Allow",
  enable: "Turn on",
  choose: "Switch",
  tryHere: "Try it here: tap and speak",
  langs: "Languages you speak",
  langsNote:
    "Each recording is written in one language. The language key on the keyboard switches between these.",
  appLang: "App language",
  about: "About",
  aboutText:
    "Speech recognition by TinyASR, Telegram's open model, running entirely on your phone. Ektebli is free software under GPL-3.0.",
  version: "Version",
};

export type Key = keyof typeof ar;
export type UiLang = "ar" | "en";

export const LANG_NAMES: Record<string, string> = {
  ar: "العربية",
  en: "English",
  es: "Español",
  it: "Italiano",
  pt: "Português",
};

let ui: UiLang = "ar";

export function initLang(): void {
  const saved = localStorage.getItem("ui");
  setLang(
    saved === "ar" || saved === "en" ? saved : navigator.language.startsWith("ar") ? "ar" : "en",
  );
}

/** The user's own choice; until then the app follows the phone. */
export function chooseLang(l: UiLang): void {
  localStorage.setItem("ui", l);
  setLang(l);
}

export function setLang(l: UiLang): void {
  ui = l;
  document.documentElement.lang = l;
  document.documentElement.dir = l === "ar" ? "rtl" : "ltr";
  document.title = t("app");
}

export const lang = (): UiLang => ui;
export const t = (k: Key): string => (ui === "ar" ? ar : en)[k];
export const strings = { ar, en };
