import { h, icon, sheet, toast } from "./dom";
import { type Key, t } from "./i18n";
import { type KeyboardOptions, type KeyboardSwitch, native, type Tool } from "./native";
import { onLeave, readStatus, status } from "./nav";
import { check, chips, group, iconButton, needMic, row, topBar } from "./ui";

const themes = {
  auto: "themeAuto",
  classic: "themeClassic",
  light: "themeLight",
  dark: "themeDark",
  black: "themeBlack",
  blend: "themeBlend",
  own: "themeOwn",
  photo: "themePhoto",
} as const;
/** Ready colours for the "own" theme: the board, the keys (as Skin.kt makes them, for the picture) and the accent. */
const ready = [
  ["themeForest", "#0b3d2e", "#2d584b", "#ffc857"],
  ["themeNight", "#14213d", "#353f58", "#fca311"],
  ["themePurple", "#2e1a47", "#4b3a61", "#f7a8d8"],
  ["themeCoffee", "#3b2a20", "#56483f", "#f0c08a"],
  ["themeRose", "#f8d7e0", "#fdf4f6", "#b3245a"],
  ["themeSand", "#f0e2c8", "#fbf7f0", "#8a4b14"],
  ["themeMint", "#cfeee3", "#f2fbf8", "#0b6b57"],
] as const;
const keep = { hour: "kbHour", day: "kbDay", always: "kbAlways" } as const;

const tryBox = () =>
  h("textarea", {
    class: "try",
    rows: 2,
    placeholder: t("tryHere"),
    aria: { label: t("tryHere") },
    dir: "auto",
  });
const page = (title: string, ...children: (HTMLElement | false)[]) => [
  topBar(title),
  h("div", { class: "page" }, ...children),
];

type Options = KeyboardOptions;
const switches = (o: Options, ...rows: [KeyboardSwitch, Key, Key?][]) =>
  h(
    "div",
    { class: "card" },
    ...rows.map(([name, title, note]) =>
      check(title, note, o.switches[name], (on) => {
        o.switches[name] = on;
        void native.setKeyboardOptions({ switches: { [name]: on } });
      }),
    ),
  );

/** Everything about the keyboard: turning it on, then a screen for each side of it. */
export async function keyboard(part?: string) {
  const o = await native.keyboardOptions();
  if (part === "letters")
    return page(
      t("kbLayouts"),
      h("p", {}, t("kbArabicNote")),
      h("h2", {}, t("kbArabic")),
      ...layoutPicker(o),
      h("h2", {}, t("kbLatin")),
      latinPicker(o),
      tryBox(),
    );
  if (part === "typing") return typing(o);
  if (part === "bar") return page(t("kbTools"), h("p", {}, t("kbToolsNote")), toolPicker(o));
  if (part === "look") return look(o);
  if (part === "phrases") return texts(o);
  if (part === "memory") return memory(o);
  const s = status();
  const ready = s.mic && s.keyboard && s.active;
  const count = Object.keys(o.shortcuts).length + o.phrases.reduce((n, f) => n + f.items.length, 0);
  return page(
    t("keyboard"),
    ready ? h("p", { class: "ready" }, icon("check"), t("kbReady")) : await setUp(),
    ready && tryBox(),
    group(
      "kbUse",
      row("letters", t("kbLayouts"), "#/keyboard/letters", t(o.arabic)),
      row("pencil", t("kbTyping"), "#/keyboard/typing"),
      row("phrases", t("kbTexts"), "#/keyboard/phrases", count > 0 && String(count)),
    ),
    group(
      "kbLook",
      row("theme", t("kbLookRow"), "#/keyboard/look", t(themes[o.theme])),
      row("tools", t("kbTools"), "#/keyboard/bar"),
    ),
    group("kbMemory", row("memory", t("kbMemoryRow"), "#/keyboard/memory", t(keep[o.keep]))),
    h(
      "button",
      { class: "secondary", onclick: () => void native.spellSettings() },
      icon("check"),
      t("kbSpell"),
    ),
    h("p", { class: "meta" }, t("kbSpellNote")),
  );
}

async function setUp() {
  const steps = h("ol", { class: "steps" });
  let shown = "";
  const refresh = async () => {
    const s = await readStatus();
    const now = JSON.stringify([s.mic, s.keyboard, s.active]);
    if (now === shown) return;
    shown = now;
    const step = (
      done: boolean,
      title: string,
      note: string,
      button: string,
      run: () => Promise<unknown>,
    ) =>
      h(
        "li",
        { class: done ? "done" : "" },
        h("i", {}, done && icon("check")),
        h("div", {}, h("strong", {}, title), note && h("p", {}, note)),
        !done &&
          h(
            "button",
            { class: "small", onclick: () => void run().catch(needMic).then(refresh) },
            button,
          ),
      );
    steps.replaceChildren(
      step(s.mic, t("kb1"), "", t("allow"), () => native.allowMic()),
      step(s.keyboard, t("kb2"), t("kb2note"), t("enable"), () => native.keyboardSettings()),
      step(s.active, t("kb3"), t("kb3note"), t("choose"), () => native.chooseKeyboard()),
    );
  };
  await refresh();
  const poll = window.setInterval(refresh, 1000); // the system's dialogs don't tell when they close
  onLeave(() => clearInterval(poll));
  return h("div", {}, h("p", { class: "lead" }, t("kbIntro")), steps);
}

function typing(o: Options) {
  return page(
    t("kbTyping"),
    h("h2", {}, t("kbWords")),
    switches(
      o,
      ["suggest", "kbSuggest"],
      ["correct", "kbCorrect", "kbCorrectNote"],
      ["mixed", "kbMixed", "kbMixedNote"],
      ["capitals", "kbCapitals"],
      ["period", "kbPeriod"],
    ),
    h("h2", {}, t("kbFingers")),
    switches(
      o,
      ["glide", "kbGlide", "kbGlideNote"],
      ["cursor", "kbCursor", "kbCursorNote"],
      ["thumb", "kbThumb", "kbThumbNote"],
    ),
    h("h2", {}, t("speech")),
    switches(o, ["commands", "kbCommands", "kbCommandsNote"]),
    tryBox(),
  );
}

function look(o: Options) {
  const themeChips = h("div", {});
  const drawTheme = () => themeChips.replaceChildren(themePicker(o, themes, drawTheme));
  drawTheme();
  return page(
    t("kbLookRow"),
    h("h2", {}, t("kbTheme")),
    themeChips,
    h("h2", {}, t("kbKeysTitle")),
    switches(
      o,
      ["numberRow", "kbNumberRow"],
      ["eastern", "kbEastern"],
      ["split", "kbSplit", "kbSplitNote"],
      ["keys", "kbKeys", "kbKeysNote"],
    ),
    h("h2", {}, t("kbPress")),
    switches(o, ["preview", "kbPreview"], ["vibrate", "kbVibrate"], ["sound", "kbSound"]),
    h("p", { class: "meta" }, t("kbSizeNote")),
    tryBox(),
  );
}

function texts(o: Options) {
  const list = h("div", { class: "shortcuts" });
  const store = () => {
    void native.setKeyboardOptions({ shortcuts: o.shortcuts });
    list.replaceChildren(
      ...Object.entries(o.shortcuts).map(([short, long]) =>
        h(
          "div",
          {},
          h("strong", { dir: "auto" }, short),
          h("span", { dir: "auto" }, long),
          iconButton("trash", `${t("delete")} ${short}`, () => {
            delete o.shortcuts[short];
            store();
          }),
        ),
      ),
    );
  };
  store();
  const short = h("input", {
    placeholder: t("kbShort"),
    aria: { label: t("kbShort") },
    dir: "auto",
  });
  const long = h("textarea", {
    placeholder: t("kbLong"),
    aria: { label: t("kbLong") },
    dir: "auto",
    rows: 2,
  });
  const form = h(
    "form",
    { class: "shortcut-form" },
    short,
    long,
    h("button", { class: "small" }, t("kbAdd")),
  );
  form.onsubmit = (e) => {
    e.preventDefault();
    const key = short.value.trim().split(/\s/)[0]?.toLowerCase();
    if (!key || !long.value.trim()) return;
    o.shortcuts[key] = long.value.trim();
    short.value = "";
    long.value = "";
    store();
  };

  return page(
    t("kbTexts"),
    h("h2", {}, t("kbShortcuts")),
    h("p", {}, t("kbShortcutsNote")),
    list,
    form,
    h("h2", {}, t("kbPhrases")),
    h("p", {}, t("kbPhrasesNote")),
    ...phraseEditor(o),
    h("p", { class: "meta" }, t("kbDates")),
  );
}

function memory(o: Options) {
  const hidden = h("div", {});
  const showHidden = () =>
    hidden.replaceChildren(
      ...(o.hidden.length ? [h("h3", {}, t("kbHidden")), h("p", {}, t("kbHiddenNote"))] : []),
      h(
        "div",
        { class: "shortcuts" },
        ...o.hidden.map((w) =>
          h(
            "div",
            {},
            h("strong", { dir: "auto" }, w),
            iconButton("trash", `${t("kbUnhide")} ${w}`, () => {
              o.hidden = o.hidden.filter((x) => x !== w);
              void native.setKeyboardOptions({ hidden: o.hidden });
              showHidden();
            }),
          ),
        ),
      ),
    );
  showHidden();

  const forget = async () => {
    const yes = await sheet<boolean>(t("kbForget"), (close) => [
      h("p", {}, t("kbForgetAsk")),
      h("button", { class: "danger", onclick: () => close(true) }, t("kbForget")),
      h("button", { class: "secondary", onclick: () => close() }, t("cancel")),
    ]);
    if (!yes) return;
    await native.forgetWords();
    toast(t("kbForgotten"));
  };

  return page(
    t("kbMemoryRow"),
    h("p", {}, t("kbMemoryNote")),
    switches(o, ["clips", "kbClips"], ["learn", "kbLearn"]),
    h("h2", {}, t("kbKeep")),
    chips(
      Object.keys(keep),
      () => o.keep,
      (v) => {
        o.keep = v as typeof o.keep;
        void native.setKeyboardOptions({ keep: o.keep });
      },
      (v) => t(keep[v as typeof o.keep]),
    ),
    h("p", { class: "meta" }, t("kbKeepNote")),
    hidden,
    h("button", { class: "secondary", onclick: () => void forget() }, t("kbForget")),
  );
}

function latinPicker(o: Options) {
  const one = (keypad: boolean, title: Key, note: Key) => {
    const box = h("input", { type: "radio", name: "latin", checked: o.keypad === keypad });
    box.onchange = () => {
      o.keypad = keypad;
      void native.setKeyboardOptions({ keypad });
    };
    return h("label", {}, h("span", {}, t(title), h("small", {}, t(note))), box);
  };
  return h(
    "div",
    { class: "card", role: "radiogroup", aria: { label: t("kbLatin") } },
    one(false, "qwerty", "qwertyNote"),
    one(true, "keypad", "latinKeypadNote"),
  );
}

/** A picture of the chosen order of Arabic letters, and the orders to choose from. */
function layoutPicker(o: KeyboardOptions) {
  const picture = h("div", { class: "layout", dir: "ltr", aria: { hidden: "true" } });
  const draw = () =>
    picture.replaceChildren(
      ...(o.arabicLayouts.find((l) => l.id === o.arabic)?.rows ?? []).map((row) =>
        h(
          "div",
          {},
          ...row.map(([label, width, kind]) => {
            const key = h(
              "span",
              { class: label.length > 4 ? "many" : (["", "act", "gap"][kind] as string) },
              label,
            );
            key.style.flexGrow = String(width);
            return key;
          }),
        ),
      ),
    );
  draw();
  const list = h(
    "div",
    { class: "card", role: "radiogroup", aria: { label: t("kbArabic") } },
    ...o.arabicLayouts.map(({ id }) => {
      const box = h("input", { type: "radio", name: "arabic", checked: id === o.arabic });
      box.onchange = () => {
        o.arabic = id;
        void native.setKeyboardOptions({ arabic: id });
        draw();
      };
      return h("label", {}, h("span", {}, t(id), h("small", {}, t(`${id}Note`))), box);
    }),
  );
  return [picture, list];
}

/** A small keyboard in the colours of a ready theme; without colours, the colourful one. */
function swatch(name: Key, on: boolean, onclick: () => void, colours?: readonly string[]) {
  const picture = h("span", { class: "mini" }, ...Array.from({ length: 8 }, () => h("i", {})));
  if (colours)
    ["--board", "--key", "--accent"].forEach((v, i) => {
      picture.style.setProperty(v, colours[i] as string);
    });
  else picture.classList.add("blend");
  return h("button", { class: "look", aria: { pressed: String(on) }, onclick }, picture, t(name));
}

function themePicker(
  o: KeyboardOptions,
  names: Record<KeyboardOptions["theme"], Key>,
  redraw: () => void,
) {
  const pickPhoto = async () => {
    const { done } = await native.pickPhoto().catch(() => ({ done: toast(t("failed")) ?? false }));
    if (done) Object.assign(o, { photo: true, theme: "photo" });
    redraw();
  };
  const set = (theme: KeyboardOptions["theme"]) => {
    if (theme === "photo" && !o.photo) return void pickPhoto();
    o.theme = theme;
    void native.setKeyboardOptions({ theme });
    redraw();
  };
  const colour = (i: number, name: Key) => {
    const box = h("input", { type: "color", value: o.colors[i] as string });
    box.onchange = () => {
      o.colors[i] = box.value;
      void native.setKeyboardOptions({ colors: o.colors });
      redraw();
    };
    return h("label", {}, h("span", {}, t(name)), box);
  };
  return h(
    "div",
    { class: "stack" },
    chips(
      Object.keys(names).filter((v) => v !== "blend"),
      () => o.theme,
      (v) => set(v as typeof o.theme),
      (v) => t(names[v as typeof o.theme]),
    ),
    h("h3", {}, t("themeReady")),
    h(
      "div",
      { class: "looks" },
      swatch("themeBlend", o.theme === "blend", () => set("blend")),
      ...ready.map(([name, board, key, accent]) =>
        swatch(
          name,
          o.theme === "own" && o.colors[0] === board && o.colors[1] === accent,
          () => {
            o.colors = [board, accent];
            o.theme = "own";
            void native.setKeyboardOptions({ colors: o.colors, theme: "own" });
            redraw();
          },
          [board, key, accent],
        ),
      ),
    ),
    o.theme === "own" && h("div", { class: "card" }, colour(0, "kbBoard"), colour(1, "kbAccent")),
    o.theme === "photo" &&
      h("button", { class: "secondary", onclick: () => void pickPhoto() }, t("kbPhoto")),
  );
}

/** Which buttons the bar has, and their order. */
function toolPicker(o: KeyboardOptions) {
  const box = h("div", { class: "order card" });
  const say = h("p", { class: "sr", role: "status" });
  const set = (tools: Tool[]) => {
    o.tools = tools;
    void native.setKeyboardOptions({ tools });
    draw();
  };
  const draw = () => {
    const on: Tool[] = o.tools.filter((x) => x !== "menu");
    const row = (x: Tool) => {
      const at = on.indexOf(x);
      const used = at >= 0;
      const name = t(`tool-${x}` as Key);
      const check = h("input", { type: "checkbox", checked: used });
      check.disabled = !used && on.length >= o.mostTools;
      check.onchange = () => {
        set(used ? on.filter((y) => y !== x) : [...on, x]);
        focus(x, "input");
      };
      const move = (by: number, key: "kbEarlier" | "kbLater") => {
        const b = iconButton(by < 0 ? "up" : "down", `${t(key)}: ${name}`, () => {
          const next = [...on];
          next.splice(at, 1);
          next.splice(at + by, 0, x);
          set(next);
          say.textContent = `${name}: ${at + by + 1} / ${on.length}`;
          focus(x, by < 0 ? "button" : "button:last-of-type");
        });
        b.disabled = at + by < 0 || at + by >= on.length;
        return b;
      };
      const el = h(
        "div",
        {},
        h("label", {}, check, h("span", {}, name)),
        used && move(-1, "kbEarlier"),
        used && move(1, "kbLater"),
      );
      el.dataset.tool = x;
      return el;
    };
    const rest: Tool[] = o.allTools.filter((x) => x !== "menu" && !on.includes(x));
    box.replaceChildren(...[...on, ...rest].map(row), say);
  };
  /** The rows were made again: the finger or screen reader stays where it was. */
  const focus = (x: Tool, what: string) => {
    const el = box.querySelector<HTMLButtonElement>(`[data-tool="${x}"] ${what}`);
    if (el && !el.disabled) el.focus();
    else box.querySelector<HTMLElement>(`[data-tool="${x}"] input`)?.focus();
  };
  draw();
  return box;
}

/** Ready messages, in folders. */
function phraseEditor(o: KeyboardOptions) {
  const list = h("div", { class: "shortcuts" });
  const store = () => {
    o.phrases = o.phrases.filter((f) => f.items.length);
    void native.setKeyboardOptions({ phrases: o.phrases });
    names.replaceChildren(...o.phrases.map((f) => h("option", { value: f.name })));
    list.replaceChildren(
      ...o.phrases.flatMap((f) => [
        h("h3", { dir: "auto" }, f.name),
        ...f.items.map((text) =>
          h(
            "div",
            {},
            h("span", { dir: "auto" }, text),
            iconButton("trash", `${t("delete")} ${text.slice(0, 40)}`, () => {
              f.items = f.items.filter((x) => x !== text);
              store();
            }),
          ),
        ),
      ]),
    );
  };
  const names = h("datalist", { id: "folders" });
  const folder = h("input", {
    placeholder: t("kbFolder"),
    aria: { label: t("kbFolder") },
    dir: "auto",
  });
  folder.setAttribute("list", "folders");
  const text = h("textarea", {
    placeholder: t("kbPhrase"),
    aria: { label: t("kbPhrase") },
    dir: "auto",
    rows: 2,
  });
  const form = h(
    "form",
    { class: "shortcut-form" },
    folder,
    text,
    h("button", { class: "small" }, t("kbAdd")),
    names,
  );
  form.onsubmit = (e) => {
    e.preventDefault();
    const what = text.value.trim();
    if (!what) return;
    const name = folder.value.trim().slice(0, 40) || t("kbGeneral");
    const f = o.phrases.find((f) => f.name === name);
    if (!f) o.phrases.push({ name, items: [what] });
    else if (!f.items.includes(what)) f.items.push(what);
    text.value = "";
    store();
  };
  store();
  return [list, form];
}
