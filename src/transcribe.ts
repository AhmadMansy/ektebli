import { h, icon, toast } from "./dom";
import { noteRow, showProgress } from "./home";
import { t } from "./i18n";
import { native } from "./native";
import { go, listen, status, whenVisible } from "./nav";
import { check, chips, topBar } from "./ui";

/** Choosing files, and how the ones before are doing. */
export async function transcribe() {
  const options = ["auto", ...status().langs];
  const saved = localStorage.getItem("fileLang") ?? "auto";
  let chosen = options.includes(saved) ? saved : "auto";
  const o = await native.keyboardOptions();

  const list = h("div", { class: "notes inside" });
  const title = h("h2", {}, t("yourFiles"));
  const refresh = async () => {
    const files = (await native.list({ query: "" })).notes.filter((n) => n.kind === "file");
    const busy = (s: string) => s === "WORKING" || s === "QUEUED";
    files.sort((a, b) => +busy(b.state) - +busy(a.state) || b.created - a.created);
    title.hidden = !files.length;
    list.replaceChildren(...files.slice(0, 15).map(noteRow));
  };
  await refresh();
  listen("job", (e) => {
    if (!e.append || !showProgress(list, e.id)) void refresh();
  });
  whenVisible(refresh);

  const choose = h("button", { class: "primary wide" }, icon("file"), t("chooseFile"));
  choose.onclick = async () => {
    choose.disabled = true;
    try {
      const { ids, failed } = await native.pick({ lang: chosen });
      if (failed) toast(t("openFailed"));
      if (ids.length === 1) go(`/note/${ids[0]}`);
      else await refresh();
    } finally {
      choose.disabled = false;
    }
  };
  // sound turning into marked lines of text
  const art = h("div", { class: "art", dir: "ltr", aria: { hidden: "true" } });
  for (const x of [30, 62, 100, 48, 78, 34, 58]) {
    const b = h("i", {});
    b.style.height = `${x}%`;
    art.append(b);
  }
  art.append(h("p", {}, h("u", {}), h("u", {}), h("u", {})));

  return [
    topBar(t("transcribe")),
    h(
      "div",
      { class: "page" },
      h("div", { class: "picker" }, art, h("p", {}, t("fileHint")), choose),
      options.length > 2 && h("h2", {}, t("fileLang")),
      options.length > 2 &&
        chips(
          options,
          () => chosen,
          (l) => {
            chosen = l;
            localStorage.setItem("fileLang", l);
          },
        ),
      h(
        "div",
        { class: "card" },
        check(
          "fillers",
          "fillersNote",
          o.switches.fillers,
          (fillers) => void native.setKeyboardOptions({ switches: { fillers } }),
        ),
      ),
      h(
        "div",
        { class: "tip" },
        icon("share"),
        h("p", {}, h("strong", {}, t("shareTip")), t("shareTipNote")),
      ),
      title,
      list,
    ),
  ];
}
