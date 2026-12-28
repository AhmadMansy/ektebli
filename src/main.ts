import "@fontsource/ibm-plex-sans-arabic/400.css";
import "@fontsource/ibm-plex-sans-arabic/600.css";
import "./styles.css";
import { h, icon, sheet, toast } from "./dom";
import { direction, duration, heading, langName, preview, when } from "./format";
import { chooseLang, initLang, LANG_NAMES, lang, t } from "./i18n";
import { type NoteMeta, native, type Status } from "./native";

const app = document.querySelector("#app") as HTMLElement;
let status: Status;

/** Undoes what the current screen set up (listeners, unsaved text). */
let leave: (() => void | Promise<void>)[] = [];
let visit = 0;

const go = (to: string) => {
  location.hash = to;
};
const replace = (to: string) => location.replace(`#${to}`);

function iconButton(name: Parameters<typeof icon>[0], label: string, onclick: () => void) {
  return h("button", { class: "icon-button", title: label, aria: { label }, onclick }, icon(name));
}

function topBar(title: string, ...actions: HTMLElement[]) {
  return h(
    "header",
    {},
    iconButton("back", t("back"), () => history.back()),
    h("h1", {}, title),
    ...actions,
  );
}

function needMic() {
  toast(t("noMic"), { label: t("openSettings"), run: () => void native.appSettings() });
}

// ---- notes

function stateLabel(n: NoteMeta): string {
  if (n.state === "QUEUED") return t("queued");
  if (n.state === "WORKING") return t("working");
  if (n.state === "STOPPED") return t("stopped");
  if (n.state === "ERROR") return t(n.error ?? "unreadable");
  return "";
}

/** "2:14 · 1:00 · العربية": each part on its own, so mixed directions keep their order. */
function facts(...parts: (string | false)[]) {
  return parts.filter((p) => !!p).flatMap((p, i) => [i ? " · " : "", h("bdi", {}, p)]);
}

function noteRow(n: NoteMeta) {
  const state = stateLabel(n);
  const el = h(
    "a",
    { class: "note", href: `#/note/${n.id}` },
    h("strong", { dir: "auto" }, heading(n)),
    preview(n) && h("p", { dir: "auto" }, preview(n)),
    h(
      "span",
      { class: "meta" },
      ...facts(when(n.created), n.seconds > 0 && duration(n.seconds)),
      state && h("b", { class: n.state === "ERROR" ? "bad" : "" }, state),
    ),
  );
  el.dataset.id = n.id;
  return el;
}

async function home() {
  const list = h("div", { class: "notes" });
  let query = "";
  let turn = 0;
  const refresh = async () => {
    const mine = ++turn;
    const { notes } = await native.list({ query });
    if (mine !== turn) return;
    if (notes.length) list.replaceChildren(...notes.map(noteRow));
    else if (query) list.replaceChildren(h("p", { class: "none" }, t("noResults")));
    else
      list.replaceChildren(
        h("div", { class: "empty" }, h("h2", {}, t("emptyTitle")), h("p", {}, t("emptyBody"))),
      );
  };
  await refresh();
  listen("recorded", refresh);
  listen("job", (e) => {
    if (!e.append) return void refresh();
    const m = list.querySelector(`[data-id="${CSS.escape(e.id)}"] b`);
    if (m) m.textContent = `${t("working")} ${Math.round(e.progress * 100)}%`;
    else void refresh();
  });
  whenVisible(refresh);

  const search = h("input", {
    type: "search",
    placeholder: t("search"),
    aria: { label: t("search") },
    oninput: () => {
      query = search.value;
      void refresh();
    },
  });
  return [
    h(
      "header",
      {},
      h("h1", {}, t("notes")),
      iconButton("keyboard", t("keyboard"), () => go("/keyboard")),
      iconButton("settings", t("settings"), () => go("/settings")),
    ),
    h("label", { class: "search" }, icon("search"), search),
    !status.keyboard &&
      h(
        "a",
        { class: "invite", href: "#/keyboard" },
        icon("keyboard"),
        h("span", {}, h("strong", {}, t("keyboard")), t("kbIntro")),
      ),
    list,
    h(
      "footer",
      { class: "actions" },
      h("button", { class: "primary", onclick: () => void record() }, icon("mic"), t("record")),
      h(
        "button",
        { class: "secondary", onclick: () => void transcribe() },
        icon("file"),
        t("transcribe"),
      ),
    ),
  ];
}

async function record(l = status.lang) {
  try {
    await native.record({ lang: l });
    status.lang = l;
    go("/record");
  } catch {
    needMic();
  }
}

async function transcribe() {
  let chosen = "auto";
  const options = ["auto", ...status.langs];
  const ok = await sheet<boolean>(t("transcribe"), (close) => [
    h("p", {}, t("fileHint")),
    options.length > 2 && h("h3", {}, t("fileLang")),
    options.length > 2 &&
      chips(
        options,
        () => chosen,
        (l) => {
          chosen = l;
        },
      ),
    h("button", { class: "primary wide", onclick: () => close(true) }, t("chooseFile")),
  ]);
  if (!ok) return;
  const { ids, failed } = await native.pick({ lang: chosen });
  if (failed) toast(t("openFailed"));
  if (ids.length === 1) go(`/note/${ids[0]}`);
}

function chips(options: string[], value: () => string, pick: (l: string) => void) {
  const box = h("div", { class: "chips", role: "group" });
  const draw = () =>
    box.replaceChildren(
      ...options.map((l) =>
        h(
          "button",
          {
            class: "chip",
            lang: l === "auto" ? lang() : l,
            aria: { pressed: String(l === value()) },
            onclick: () => {
              pick(l);
              draw();
            },
          },
          l === "auto" ? t("auto") : langName(l),
        ),
      ),
    );
  draw();
  return box;
}

// ---- recording

async function recording() {
  status = await native.status();
  const id = status.recording;
  const fixed = h("span", {});
  const wet = h("mark", {}); // still being heard: like fresh marker ink
  const text = h("div", { class: "live", aria: { live: "off" } }, h("p", {}, fixed, wet));
  const prompt = h("p", { class: "prompt" }, t("speak"));
  const mic = h("div", { class: "meter" });
  let switching = "";
  let finished = false;

  if (id) {
    const n = await native.get({ id });
    fixed.textContent = n.text;
    status.lang = n.lang;
  }
  text.dir = direction(fixed.textContent ?? "", status.lang);
  const draw = () => {
    const any = !!(fixed.textContent || wet.textContent);
    prompt.hidden = any;
    langs.classList.toggle("locked", any);
    for (const b of langs.querySelectorAll("button")) b.disabled = any;
    if (any) text.dir = direction((fixed.textContent ?? "") + wet.textContent, status.lang);
    text.scrollTop = text.scrollHeight;
  };
  const langs = chips(
    status.langs,
    () => status.lang,
    (l) => {
      if (l === status.lang) return;
      switching = l; // nothing said yet: start again in the other language
      status.lang = l;
      void native.stopRecording();
    },
  );

  listen("level", (e) => mic.style.setProperty("--level", String(e.level)));
  listen("live", (e) => {
    fixed.append(e.commit);
    wet.textContent = e.partial;
    draw();
  });
  listen("recorded", (e) => {
    if (switching) {
      const l = switching;
      switching = "";
      void native.record({ lang: l }).catch(needMic);
      return;
    }
    finished = true;
    if (e.error) toast(t("recordError"));
    else if (e.empty) toast(t("nothingHeard"));
    if (e.empty) replace("/");
    else replace(`/note/${e.id}`);
  });
  whenVisible(async () => {
    // it can end while we are away (from the notification)
    if (!finished && !switching && !(await native.status()).recording) replace("/");
  });

  const done = h("button", { class: "stop", aria: { label: t("done") } }, h("i", {}));
  done.onclick = () => {
    done.disabled = true;
    hint.textContent = t("finishing");
    void native.stopRecording();
  };
  const hint = h("span", {}, t("done"));
  draw();
  return [h("div", { class: "record" }, langs, prompt, text, h("footer", {}, mic, done, hint))];
}

// ---- one note

async function note(id: string) {
  const n = await native.get({ id });
  const busy = () => n.state === "QUEUED" || n.state === "WORKING";
  const title = h("input", {
    class: "title",
    value: n.title,
    placeholder: t("title"),
    aria: { label: t("title") },
    dir: "auto",
  });
  const area = h("textarea", {
    value: n.text,
    placeholder: t("writeHere"),
    aria: { label: t("writeHere") },
    readOnly: busy(),
  });
  const bar = h("progress", { max: 1 });
  const state = h("span", {});
  const stop = h("button", { class: "text", onclick: () => void native.cancel({ id }) }, t("stop"));
  const work = h("div", { class: "work" }, h("div", {}, state, stop), bar);
  const info = h("p", { class: "meta" });
  const draw = () => {
    info.replaceChildren(
      ...facts(when(n.created), n.seconds > 0 && duration(n.seconds), langName(n.lang)).filter(
        (x) => !!x,
      ),
    );
    area.readOnly = busy();
    area.placeholder = busy() ? "" : t("writeHere");
    area.dir = direction(area.value, n.lang);
    state.textContent = stateLabel(n);
    work.classList.toggle("bad", n.state === "ERROR");
    work.hidden = n.state === "DONE";
    bar.hidden = stop.hidden = !busy();
  };

  let dirty = false;
  let timer = 0;
  const save = async () => {
    clearTimeout(timer);
    if (!dirty) return;
    dirty = false;
    await native.save({ id, title: title.value.trim(), ...(busy() ? {} : { text: area.value }) });
  };
  title.oninput = area.oninput = () => {
    dirty = true;
    clearTimeout(timer);
    timer = window.setTimeout(save, 600);
  };
  leave.push(save);
  const hidden = () => {
    if (document.hidden) void save();
  };
  document.addEventListener("visibilitychange", hidden);
  leave.push(() => document.removeEventListener("visibilitychange", hidden));

  listen("job", async (e) => {
    if (e.id !== id) return;
    n.state = e.state;
    if (e.append) {
      const end = area.scrollHeight - area.scrollTop - area.clientHeight < 60;
      area.value += e.append;
      if (end) area.scrollTop = area.scrollHeight;
      bar.value = e.progress;
    }
    if (!busy()) Object.assign(n, await native.get({ id }), { title: title.value });
    draw();
  });
  if (n.state === "QUEUED" || n.state === "WORKING") bar.removeAttribute("value");
  draw();

  const share = async () => {
    await save();
    const f = await sheet<"text" | "txt" | "srt">(t("share"), (close) =>
      (
        [
          ["text", "shareText"],
          ["txt", "shareTxt"],
          ...(n.subtitles ? [["srt", "shareSrt"] as const] : []),
        ] as const
      ).map(([f, label]) => h("button", { class: "option", onclick: () => close(f) }, t(label))),
    );
    if (f) await native.share({ id, format: f });
  };
  const copy = async () => {
    await navigator.clipboard.writeText(area.value);
    toast(t("copied"));
  };
  const remove = async () => {
    const yes = await sheet<boolean>(t("deleteAsk"), (close) => [
      h("button", { class: "danger wide", onclick: () => close(true) }, t("delete")),
      h("button", { class: "secondary wide", onclick: () => close() }, t("cancel")),
    ]);
    if (!yes) return;
    dirty = false;
    await native.remove({ id });
    history.back();
  };
  return [
    topBar(
      "",
      iconButton("trash", t("delete"), () => void remove()),
      iconButton("copy", t("copy"), () => void copy()),
      iconButton("share", t("share"), () => void share()),
    ),
    h("div", { class: "paper" }, title, info, work, area),
  ];
}

// ---- voice keyboard set-up

async function keyboard() {
  const steps = h("ol", { class: "steps" });
  let shown = "";
  const refresh = async () => {
    status = await native.status();
    const now = JSON.stringify([status.mic, status.keyboard, status.active]);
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
      step(status.mic, t("kb1"), "", t("allow"), () => native.allowMic()),
      step(status.keyboard, t("kb2"), t("kb2note"), t("enable"), () => native.keyboardSettings()),
      step(status.active, t("kb3"), t("kb3note"), t("choose"), () => native.chooseKeyboard()),
    );
  };
  await refresh();
  const poll = window.setInterval(refresh, 1000); // the system's dialogs don't tell when they close
  leave.push(() => clearInterval(poll));
  return [
    topBar(t("keyboard")),
    h(
      "div",
      { class: "page" },
      h("p", { class: "lead" }, t("kbIntro")),
      steps,
      h("textarea", {
        class: "try",
        rows: 3,
        placeholder: t("tryHere"),
        aria: { label: t("tryHere") },
        dir: "auto",
      }),
    ),
  ];
}

// ---- settings

function settings() {
  const all = Object.keys(LANG_NAMES);
  const langs = h("div", { class: "checks" });
  for (const l of all) {
    const box = h("input", { type: "checkbox", checked: status.langs.includes(l) });
    box.onchange = () => {
      const next = box.checked ? [...status.langs, l] : status.langs.filter((x) => x !== l);
      if (!next.length) {
        box.checked = true;
        return;
      }
      status.langs = next;
      if (!next.includes(status.lang)) status.lang = next[0] as string;
      void native.setLanguages({ langs: next, lang: status.lang });
    };
    langs.append(h("label", { lang: l }, box, langName(l)));
  }
  return [
    topBar(t("settings")),
    h(
      "div",
      { class: "page" },
      h("h2", {}, t("langs")),
      h("p", {}, t("langsNote")),
      langs,
      h("h2", {}, t("appLang")),
      chips(["ar", "en"], lang, (l) => {
        chooseLang(l as "ar" | "en");
        void render();
      }),
      h("h2", {}, t("about")),
      h("p", {}, t("aboutText")),
      h("p", { class: "meta" }, `${t("version")} ${status.version}`),
    ),
  ];
}

// ---- frame

/** Subscribes until the screen is left. */
const listen: typeof native.addListener = (event, f) => {
  const handle = native.addListener(event, f);
  leave.push(async () => (await handle).remove());
  return handle;
};

function whenVisible(f: () => void) {
  const on = () => {
    if (!document.hidden) f();
  };
  document.addEventListener("visibilitychange", on);
  leave.push(() => document.removeEventListener("visibilitychange", on));
}

async function render() {
  const mine = ++visit;
  const cleanup = leave;
  leave = [];
  await Promise.all(cleanup.map((f) => f()));
  status = await native.status();
  if (mine !== visit) return;
  const [, page, id] = location.hash.split("/");
  let content: Awaited<ReturnType<typeof home>>;
  try {
    if (page === "note" && id) content = await note(id);
    else if (page === "record") content = await recording();
    else if (page === "keyboard") content = await keyboard();
    else if (page === "settings") content = settings();
    else content = await home();
  } catch {
    if (mine === visit) replace("/"); // the note is gone
    return;
  }
  if (mine !== visit) return;
  app.replaceChildren(...content.filter((c) => !!c));
  app.dataset.page = page || "home";
}

initLang();
addEventListener("hashchange", () => void render());
void native.addListener("shared", (e) => (e.id ? go(`/note/${e.id}`) : toast(t("openFailed"))));
void native.addListener("setup", () => go("/keyboard"));
void native.status().then((s) => {
  if (s.recording && !location.hash.includes("record")) replace("/record");
  else void render();
});
