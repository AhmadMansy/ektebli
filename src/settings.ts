import { h, icon, toast } from "./dom";
import { langName } from "./format";
import { chooseLang, type Key, LANG_NAMES, lang, t } from "./i18n";
import { type KeyboardSwitch, native } from "./native";
import { here, onLeave, replace, status } from "./nav";
import { applyTheme, THEMES, type Theme, theme } from "./theme";
import { check, group, row, topBar } from "./ui";

export const SITE = "https://sanabelapps.com/";
const page = () => `${SITE}${lang() === "ar" ? "" : "en/"}opensource/ektebli/`;
const PRIVACY = `${SITE}apps/ektebli/privacy/`;

export async function settings(part?: string): Promise<(HTMLElement | false)[]> {
  if (part === "speech") return speech();
  if (part === "backup") return backup();
  if (part === "about") return about();
  if (part === "licences") return licences();
  const s = status();
  return [
    topBar(t("settings")),
    h(
      "div",
      { class: "page" },
      h("h2", {}, t("theme")),
      choice(
        THEMES.map((x) => [x, t(`theme-${x}`)]),
        theme(),
        (v) => applyTheme(v as Theme),
      ),
      h("h2", {}, t("appLang")),
      choice(
        [
          ["ar", "العربية"],
          ["en", "English"],
        ],
        lang(),
        (l) => {
          chooseLang(l as "ar" | "en");
          replace(here());
        },
      ),
      group(
        "writing",
        row(
          "mic",
          t("speech"),
          "#/settings/speech",
          s.langs.map((l) => `\u2068${langName(l)}\u2069`).join(lang() === "ar" ? "، " : ", "),
        ),
        row("keyboard", t("keyboard"), "#/keyboard", t(s.keyboard && s.active ? "isOn" : "isOff")),
      ),
      group("yourData", row("backup", t("backup"), "#/settings/backup")),
      group(
        "about",
        row("info", t("aboutRow"), "#/settings/about", `${t("version")} ${s.version}`),
        row("site", t("moreApps"), SITE),
      ),
    ),
  ];
}

/** A few choices side by side, one of them on. */
function choice(options: (readonly [string, string])[], value: string, pick: (v: string) => void) {
  const box = h("div", { class: "choice", role: "radiogroup" });
  const name = `c${options[0]?.[0]}`;
  for (const [v, label] of options) {
    const input = h("input", { type: "radio", name, checked: v === value });
    input.onchange = () => pick(v);
    box.append(h("label", {}, input, h("span", {}, label)));
  }
  return box;
}

async function speech() {
  const o = await native.keyboardOptions();
  const s = status();
  const one = (name: KeyboardSwitch, title: Key, note: Key) =>
    check(
      title,
      note,
      o.switches[name],
      (on) => void native.setKeyboardOptions({ switches: { [name]: on } }),
    );
  const names = h("textarea", {
    class: "try",
    rows: 4,
    value: o.names.join("\n"),
    placeholder: t("namesHint"),
    aria: { label: t("names") },
    dir: "auto",
  });
  const saveNames = () => native.setKeyboardOptions({ names: names.value.split("\n") });
  names.onchange = () => void saveNames();
  onLeave(saveNames);
  const all = Object.keys(LANG_NAMES);
  const langs = h("div", { class: "card" });
  for (const l of all) {
    const box = h("input", { type: "checkbox", checked: s.langs.includes(l) });
    box.onchange = () => {
      const next = box.checked ? [...s.langs, l] : s.langs.filter((x) => x !== l);
      if (!next.length) {
        box.checked = true;
        return;
      }
      s.langs = next;
      if (!next.includes(s.lang)) s.lang = next[0] as string;
      void native.setLanguages({ langs: next, lang: s.lang });
    };
    langs.append(h("label", { lang: l }, h("span", {}, langName(l)), box));
  }
  return [
    topBar(t("speech")),
    h(
      "div",
      { class: "page" },
      h("h2", {}, t("langs")),
      langs,
      h("p", { class: "meta" }, t("langsNote")),
      h("h2", {}, t("recordings")),
      h(
        "div",
        { class: "card" },
        one("audio", "keepAudio", "keepAudioNote"),
        one("fillers", "fillers", "fillersNote"),
      ),
      h("h2", {}, t("names")),
      h("p", {}, t("namesNote")),
      names,
    ),
  ];
}

function backup() {
  const file = async (
    f: () => Promise<{ done: boolean; notes?: number; missing?: number }>,
    done: Key,
  ) => {
    try {
      const r = await f();
      if (!r.done) return;
      if (r.missing) toast(`${t("backupMissing")} (${r.missing})`);
      else toast(`${t(done)}${r.notes === undefined ? "" : ` (${r.notes})`}`);
      if (r.notes !== undefined) replace(here());
    } catch {
      toast(t("failed"));
    }
  };

  return [
    topBar(t("backup")),
    h(
      "div",
      { class: "page" },
      h("p", {}, t("backupNote")),
      h(
        "button",
        { class: "primary", onclick: () => void file(native.backup, "backupDone") },
        icon("backup"),
        t("backupMake"),
      ),
      h(
        "button",
        { class: "secondary", onclick: () => void file(native.restoreBackup, "backupRead") },
        t("backupTake"),
      ),
      h("p", { class: "meta" }, t("backupTakeNote")),
    ),
  ];
}

/** The texts that the libraries' licences ask us to carry: scripts/licences.mjs. */
async function licences() {
  const text = await (await fetch("licences.txt")).text();
  return [
    topBar(t("licences")),
    h("div", { class: "page" }, h("pre", { class: "legal", dir: "ltr", lang: "en" }, text)),
  ];
}

function about() {
  return [
    topBar(t("aboutRow")),
    h(
      "div",
      { class: "page" },
      h(
        "div",
        { class: "brand" },
        h("h1", { class: "mark" }, h("span", {}, t("app"))),
        h("p", {}, t("aboutText")),
      ),
      group(
        "",
        row("site", t("madeBy"), SITE, "sanabelapps.com"),
        row("source", t("openSource"), page(), "Apache 2.0"),
        row("lock", t("privacy"), PRIVACY),
        row("mail", t("contact"), "mailto:support@sanabelapps.com?subject=Ektebli"),
      ),
      h("p", { class: "meta" }, t("openSourceNote")),
      h("h2", {}, t("credits")),
      h(
        "ul",
        { class: "credits", dir: "ltr" },
        ...[
          ["TinyASR by Telegram", "Apache 2.0"],
          ["Silero VAD", "MIT"],
          ["libtashkeel", "MIT"],
          ["FrequencyWords", "CC BY-SA 4.0"],
          ["Egyptian Arabic-English Parallel Corpus", "CC BY 4.0"],
          ["Tatoeba", "CC BY 2.0 FR"],
          ["LDNOOBW", "CC BY 4.0"],
          ["Unicode CLDR", "Unicode License"],
          ["Capacitor", "MIT"],
          ["IBM Plex Sans Arabic", "OFL"],
          ["Material Icons", "Apache 2.0"],
        ].map(([name, licence]) =>
          h("li", {}, h("span", {}, name as string), h("small", {}, licence as string)),
        ),
      ),
      group("", row("info", t("licences"), "#/settings/licences")),
      h("p", { class: "meta" }, `${t("version")} ${status().version}`),
    ),
  ];
}
