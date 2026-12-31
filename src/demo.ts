import type { EktebliPlugin, Events, KeyboardOptions, LayoutKey, Note, Status } from "./native";

/** Stand-in for the phone in a desktop browser: for UI work and the Playwright tests. */
export function createDemo(): EktebliPlugin {
  const now = Date.now();
  const notes = new Map<string, Note>();
  const add = (n: Partial<Note> & { id: string }) =>
    notes.set(n.id, {
      kind: "voice",
      title: "",
      lang: "ar",
      state: "DONE",
      created: now,
      seconds: 0,
      text: "",
      subtitles: false,
      pinned: false,
      tags: [],
      sound: false,
      soundSize: 0,
      ...n,
    });
  add({
    id: "1",
    seconds: 14,
    created: now - 26e5,
    text: "محتاج أعدي على الصيدلية قبل ما أروح، وأكلم أحمد عشان معاد بكرة.",
  });
  add({
    id: "2",
    kind: "file",
    title: "الأيام - الفصل الأول",
    seconds: 2710,
    created: now - 9e7,
    subtitles: true,
    sound: true,
    tags: ["كتب"],
    text: "لا يذكر لهذا اليوم اسما، ولا يستطيع أن يضعه حيث وضعه الله من الشهر والسنة.\n\nوإنما يقرب ذلك تقريبا.",
  });
  add({
    id: "3",
    lang: "en",
    seconds: 31,
    created: now - 2.6e8,
    text: "Ideas for the talk: start with the demo, keep the slides under ten.",
  });
  const status: Status = {
    mic: true,
    keyboard: false,
    active: false,
    lang: "ar",
    langs: ["ar", "en"],
    version: "demo",
  };
  const options: KeyboardOptions = {
    switches: {
      suggest: true,
      correct: true,
      glide: true,
      learn: true,
      clips: true,
      numberRow: true,
      eastern: true,
      capitals: true,
      period: true,
      preview: true,
      vibrate: true,
      sound: false,
      cursor: true,
      mixed: true,
      commands: true,
      keys: false,
      thumb: true,
      fillers: false,
      audio: false,
      split: false,
    },
    keypad: false,
    shortcuts: {},
    arabic: "ektebli",
    arabicLayouts: (
      [
        ["ektebli", "ذ1234567890/ضصثقفغعهخحج/شسيبلاتنمكط/ئءؤردىةوزظ<"],
        ["windows", "ذ1234567890_/ضصثقفغعهخحجد/شسيبلاتنمكط_/ئءؤرﻻىةوزظ<<"],
        ["asus", "_1234567890_/ضصثقفغعهخحجـ/شسيبلاتنمكط_/ئءؤرذدىةوزظ<"],
        ["android", "1234567890_/ضصثقفغعهخحج/شسيبلاتنمكط/ذءؤرىةوزظد<"],
        ["iphone", "1234567890_/ضصثقفغعهخحج/شسيبلاتنمكة/ءظطذدزروى<<"],
        ["wide", "1234567890/ضصقفغعهخحج/شسيبلاتنمك/طثرذدةوزظ<"],
        ["phonetic", "1234567890_/قشعرتطويهةث/اسدفغحجكلضظ/زخصذبنمءى<<"],
        ["azerty", "_1234567890_/ضصثقفغعهخحجد/شسيبلاتنمكطذ/ئءؤرﻻىةوزظ<<"],
        ["alphabet", "1234567890_/زرذدخحجثتبا/كقفغعظطضصشس/ىةءيوهنمل<<"],
        ["tablet", "1234567890<<</ضصثقفغعهخحجـ_/<شسيبلاتنمكطد/ئءؤرذىةوزظ<<<"],
        ["keypad", "؟,ب ت ة ث,ا ء,</س ش ص ض,د ذ ر ز,ج ح خ,0/ن ه و ي,ف ق ك ل م,ط ظ ع غ,-"],
        ["invented", "1234567890_/ضزقفونكهذىظ/طةدريالتشغء/ثخجحبمعسصئ<"],
      ] as const
    ).map(([id, rows]) => ({
      id,
      rows: rows
        .split("/")
        .map((r) =>
          (r.includes(",") ? r.split(",") : [...r]).map(
            (c): LayoutKey => (c === "<" ? ["", 1, 1] : c === "_" ? ["", 1, 2] : [c, 1, 0]),
          ),
        ),
    })),
    keep: "always",
    hidden: ["كلمه"],
    theme: "classic",
    colors: ["#f7d9c4", "#b3341f"],
    photo: false,
    tools: ["emoji", "numpad", "control", "clips", "voice", "menu"],
    allTools: [
      "emoji",
      "numpad",
      "control",
      "clips",
      "voice",
      "phrases",
      "text",
      "size",
      "language",
      "float",
      "undo",
      "menu",
    ],
    mostTools: 7,
    phrases: [],
    names: [],
  };
  const listeners: { [K in keyof Events]?: ((e: Events[K]) => void)[] } = {};
  const emit = <K extends keyof Events>(k: K, e: Events[K]) => {
    for (const f of listeners[k] ?? []) f(e);
  };
  const said = "فكرة للتطبيق الجديد: نخلي المستخدم يتكلم، والكلام يتكتب لوحده".split(" ");
  let timer = 0;
  let before = ""; // text of the note that a recording goes on with
  const thrown = new Map<string, Note>();
  let player = 0;
  let at = 0;

  return {
    async list({ query, tag }) {
      const all = [...notes.values()].filter(
        (n) => (n.title + n.text + n.tags).includes(query) && (!tag || n.tags.includes(tag)),
      );
      return {
        notes: all
          .sort((a, b) => +b.pinned - +a.pinned || b.created - a.created)
          .map(({ text, ...n }) => ({ ...n, preview: text.slice(0, 160) })),
        tags: [...new Set([...notes.values()].flatMap((n) => n.tags))],
      };
    },
    async get({ id }) {
      const n = notes.get(id);
      if (!n) throw new Error("gone");
      return { ...n };
    },
    async save({ id = String(Date.now()), ...o }) {
      if (!notes.has(id)) add({ id, kind: "text", created: Date.now() });
      Object.assign(notes.get(id) as Note, o);
      return { id };
    },
    async remove({ id }) {
      const n = notes.get(id);
      if (n) thrown.set(id, n);
      notes.delete(id);
    },
    async restore({ id }) {
      const n = thrown.get(id);
      if (n) notes.set(id, n);
    },
    async pieces({ id }) {
      const words = (notes.get(id)?.text ?? "").split(/(?<=[.،])\s*/).filter(Boolean);
      return { pieces: words.map((w, i) => [i * 4, i * 4 + 4, w]) };
    },
    async play({ id, at: from }) {
      at = from ?? at;
      clearInterval(player);
      const tell = () => emit("playing", { id, playing: true, at, length: 12 });
      tell();
      player = window.setInterval(() => {
        at += 0.2;
        tell();
      }, 200);
    },
    async pause() {
      clearInterval(player);
      emit("playing", { id: "", playing: false, at, length: 12 });
    },
    async dropSound({ id }) {
      Object.assign(notes.get(id) ?? {}, { sound: false, soundSize: 0 });
    },
    async backup() {
      return { done: true };
    },
    async restoreBackup() {
      return { done: true, notes: 2 };
    },
    async pickPhoto() {
      Object.assign(options, { photo: true, theme: "photo" });
      return { done: true };
    },
    async spellSettings() {},
    async share() {},
    async record({ lang, id: old }) {
      const id = old ?? String(Date.now());
      before = old ? `${notes.get(old)?.text}\n\n` : "";
      if (!old) add({ id, lang, state: "WORKING", created: Date.now() });
      (notes.get(id) as Note).text = before;
      status.recording = id;
      let k = 0;
      timer = window.setInterval(() => {
        emit("level", { level: Math.random() });
        if (++k % 4) return;
        const w = k / 4;
        const cut = w > 5 ? 5 : 0;
        const commit = w === 6 ? said.slice(0, 5).join(" ") : "";
        (notes.get(id) as Note).text += commit;
        emit("live", { id, commit, partial: (cut ? " " : "") + said.slice(cut, w).join(" ") });
      }, 100);
    },
    async stopRecording() {
      clearInterval(timer);
      const id = status.recording;
      if (!id) return;
      status.recording = undefined;
      Object.assign(notes.get(id) as Note, {
        state: "DONE",
        text: before + said.join(" "),
        seconds: 6,
      });
      emit("recorded", { id, empty: false, kept: !!before });
    },
    async allowMic() {
      status.mic = true;
    },
    async pick() {
      const id = String(Date.now());
      add({
        id,
        kind: "file",
        title: "محاضرة",
        state: "WORKING",
        created: Date.now(),
        seconds: 60,
      });
      let k = 0;
      const t = setInterval(() => {
        const n = notes.get(id);
        if (!n) return clearInterval(t);
        const append = `${k ? " " : ""}الجملة رقم ${k + 1}.`;
        n.text += append;
        if (++k < 10) return emit("job", { id, state: "WORKING", append, progress: k / 10 });
        clearInterval(t);
        n.state = "DONE";
        n.subtitles = true;
        emit("job", { id, state: "DONE", progress: 1 });
      }, 300);
      return { ids: [id], failed: 0 };
    },
    async cancel({ id }) {
      Object.assign(notes.get(id) ?? {}, { state: "STOPPED" });
    },
    async status() {
      return { ...status };
    },
    async look() {},
    async setLanguages(o) {
      Object.assign(status, o);
    },
    async keyboardOptions() {
      return structuredClone(options);
    },
    async setKeyboardOptions({ switches, ...o }) {
      Object.assign(options.switches, switches);
      Object.assign(options, o);
    },
    async forgetWords() {},
    async keyboardSettings() {
      status.keyboard = true;
    },
    async appSettings() {},
    async chooseKeyboard() {
      status.active = true;
    },
    async addListener(k, f) {
      const all = (listeners[k] ?? []) as ((e: Events[typeof k]) => void)[];
      all.push(f);
      Object.assign(listeners, { [k]: all });
      return { remove: async () => void all.splice(all.indexOf(f), 1) };
    },
  };
}
