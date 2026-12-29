import { h, icon } from "./dom";
import { day, duration, heading, preview, time } from "./format";
import { t } from "./i18n";
import { progress, progressText } from "./jobs";
import { type NoteMeta, native } from "./native";
import { go, listen, status, whenVisible } from "./nav";
import { record } from "./record";
import { chips, facts, iconButton, NOTE_ICONS, stateLabel } from "./ui";

export function noteRow(n: NoteMeta) {
  const state = stateLabel(n);
  const busy = n.state === "WORKING";
  const bar = h("progress", { max: 1 });
  const at = progress(n.id);
  if (at !== undefined) bar.value = at;
  const el = h(
    "a",
    { class: `note ${n.kind}`, href: `#/note/${n.id}` },
    h("i", {}, icon(NOTE_ICONS[n.kind])),
    h(
      "div",
      {},
      h("strong", { dir: "auto" }, heading(n)),
      preview(n) && !state && h("p", { dir: "auto" }, preview(n)),
      state && h("b", { class: n.state === "ERROR" ? "bad" : "" }, state),
      busy && bar,
      h(
        "span",
        { class: "meta" },
        ...facts(time(n.created), n.seconds > 0 && duration(n.seconds), ...n.tags),
      ),
    ),
  );
  el.dataset.id = n.id;
  return el;
}

/** Moves the bar of a file that is being written; false when it isn't on this screen. */
export function showProgress(list: HTMLElement, id: string): boolean {
  const el = list.querySelector(`[data-id="${CSS.escape(id)}"]`);
  const bar = el?.querySelector("progress");
  const label = el?.querySelector("b");
  if (!bar || !label) return false;
  bar.value = progress(id) ?? 0;
  label.textContent = progressText(id);
  return true;
}

/** Under headings: pinned ones, then by day. */
function sections(notes: NoteMeta[]) {
  const out: HTMLElement[] = [];
  let last = "";
  for (const n of notes) {
    const title = n.pinned ? t("pinned") : day(n.created);
    if (title !== last) out.push(h("h2", {}, title));
    last = title;
    out.push(noteRow(n));
  }
  return out;
}

export async function home() {
  const list = h("div", { class: "notes" });
  let query = "";
  let tag = "";
  let turn = 0;
  const tagBar = h("div", { class: "tags" });
  const refresh = async () => {
    const mine = ++turn;
    const { notes, tags } = await native.list({ query, tag });
    if (mine !== turn) return;
    if (tag && !tags.includes(tag)) {
      tag = "";
      return void refresh();
    }
    search.parentElement?.toggleAttribute("hidden", !notes.length && !query && !tag);
    tagBar.hidden = !tags.length;
    tagBar.replaceChildren(
      chips(
        ["", ...tags],
        () => tag,
        (v) => {
          tag = v;
          void refresh();
        },
        (v) => v || t("allNotes"),
      ),
    );
    if (notes.length) list.replaceChildren(...sections(notes));
    else if (query) list.replaceChildren(h("p", { class: "none" }, t("noResults")));
    else
      list.replaceChildren(
        h("div", { class: "empty" }, h("h2", {}, t("emptyTitle")), h("p", {}, t("emptyBody"))),
      );
  };
  const search = h("input", {
    type: "search",
    placeholder: t("search"),
    aria: { label: t("search") },
    oninput: () => {
      query = search.value;
      void refresh();
    },
  });
  const field = h("label", { class: "search" }, icon("search"), search);
  await refresh();
  listen("recorded", refresh);
  listen("job", (e) => {
    if (!e.append || !showProgress(list, e.id)) void refresh();
  });
  whenVisible(refresh);

  const { recording, keyboard } = status();
  return [
    h(
      "header",
      {},
      h("h1", { class: "mark" }, h("span", {}, t("app"))),
      iconButton("keyboard", t("keyboard"), () => go("/keyboard")),
      iconButton("settings", t("settings"), () => go("/settings")),
    ),
    field,
    tagBar,
    !!recording &&
      h(
        "a",
        { class: "invite", href: "#/record" },
        icon("mic"),
        h("strong", {}, t("recordingNow")),
      ),
    !keyboard &&
      h(
        "a",
        { class: "invite", href: "#/keyboard" },
        icon("keyboard"),
        h("span", {}, h("strong", {}, t("kbInvite")), t("kbInviteNote")),
      ),
    list,
    h(
      "footer",
      { class: "dock" },
      dock("file", "transcribe", "dockFile", () => go("/transcribe")),
      dock("mic", "record", "dockRecord", () => (recording ? go("/record") : void record())),
      dock("pencil", "write", "dockWrite", () => void write()),
    ),
  ];
}

function dock(
  name: "file" | "mic" | "pencil",
  label: "transcribe" | "record" | "write",
  short: "dockFile" | "dockRecord" | "dockWrite",
  onclick: () => void,
) {
  return h(
    "button",
    { class: name, aria: { label: t(label) }, onclick },
    h("i", {}, icon(name)),
    t(short),
  );
}

/** A note without speaking; the note screen drops it again if nothing gets written. */
async function write() {
  const { id } = await native.save({ text: "" });
  go(`/note/${id}`);
}
