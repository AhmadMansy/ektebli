import { h, icon, sheet, toast } from "./dom";
import { direction, duration, langName, when } from "./format";
import { t } from "./i18n";
import { progress } from "./jobs";
import { type Note, native, type ShareFormat } from "./native";
import { here, listen, onLeave, replace, status, up } from "./nav";
import { record } from "./record";
import { facts, iconButton, stateLabel, topBar } from "./ui";

export async function note(id: string) {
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
  const stay = h("p", { class: "meta" }, t("stayNote"));
  const work = h("div", { class: "work" }, h("div", {}, state, stop), bar, stay);
  const info = h("p", { class: "meta" });
  const tags = h("div", { class: "tags" });
  const drawTags = () =>
    tags.replaceChildren(
      ...n.tags.map((x) =>
        h("button", { class: "tag", onclick: () => void editTags() }, h("bdi", {}, x)),
      ),
      h("button", { class: "tag", onclick: () => void editTags() }, icon("tag"), t("tags")),
    );
  const editTags = async () => {
    const all = (await native.list({ query: "" })).tags;
    const box = h("input", { class: "field", placeholder: t("newTag"), dir: "auto" });
    box.setAttribute("aria-label", t("newTag"));
    const chosen = new Set(n.tags);
    const ok = await sheet<boolean>(t("tags"), (close) => {
      const options = [...new Set([...all, ...n.tags])];
      const form = h(
        "form",
        { class: "shortcut-form" },
        options.length > 0 &&
          h(
            "div",
            { class: "chips" },
            ...options.map((x) => {
              const b = h(
                "button",
                { class: "chip", type: "button", aria: { pressed: String(chosen.has(x)) } },
                x,
              );
              b.onclick = () => {
                if (!chosen.delete(x)) chosen.add(x);
                b.setAttribute("aria-pressed", String(chosen.has(x)));
              };
              return b;
            }),
          ),
        box,
        h("button", { class: "primary wide" }, t("done")),
      );
      form.onsubmit = (e) => {
        e.preventDefault();
        close(true);
      };
      return [form];
    });
    if (!ok) return;
    const add = box.value.trim().slice(0, 40);
    if (add) chosen.add(add);
    n.tags = [...chosen];
    await native.save({ id, tags: n.tags });
    drawTags();
  };
  drawTags();

  const words = () => {
    const c = area.value.match(/[^\s]+/g)?.length ?? 0;
    return c > 0 && t("words").replace("{}", c.toLocaleString("en"));
  };
  const draw = () => {
    info.replaceChildren(
      ...facts(when(n.created), n.seconds > 0 && duration(n.seconds), langName(n.lang), words()),
    );
    area.readOnly = busy();
    area.placeholder = busy() ? "" : t("writeHere");
    area.dir = direction(area.value, n.lang);
    state.textContent = stateLabel(n);
    work.classList.toggle("bad", n.state === "ERROR");
    work.hidden = n.state === "DONE";
    bar.hidden = stop.hidden = stay.hidden = !busy();
  };

  let dirty = false;
  let timer = 0;
  const save = async () => {
    clearTimeout(timer);
    if (!dirty) return;
    dirty = false;
    await native.save({ id, title: title.value.trim(), ...(busy() ? {} : { text: area.value }) });
  };
  let removed = false;
  title.oninput = area.oninput = () => {
    dirty = true;
    clearTimeout(timer);
    timer = window.setTimeout(save, 600);
  };
  onLeave(async () => {
    await save();
    if (n.kind === "text" && !removed && !title.value.trim() && !area.value.trim())
      await native.remove({ id });
  });
  const hidden = () => {
    if (document.hidden) void save();
  };
  document.addEventListener("visibilitychange", hidden);
  onLeave(() => document.removeEventListener("visibilitychange", hidden));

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
  if (n.state === "QUEUED" || n.state === "WORKING") {
    const at = progress(id);
    if (at === undefined) bar.removeAttribute("value");
    else bar.value = at;
  }
  draw();

  const share = async () => {
    await save();
    const f = await sheet<ShareFormat>(t("share"), (close) =>
      (
        [
          ["text", "shareText"],
          ["pdf", "sharePdf"],
          ["docx", "shareDocx"],
          ["txt", "shareTxt"],
          ...(n.subtitles
            ? ([
                ["srt", "shareSrt"],
                ["vtt", "shareVtt"],
              ] as const)
            : []),
          ...(n.soundSize && n.kind === "voice" ? [["sound", "shareSound"] as const] : []),
        ] as const
      ).map(([f, label]) => h("button", { class: "option", onclick: () => close(f) }, t(label))),
    );
    if (f) await native.share({ id, format: f }).catch(() => toast(t("failed")));
  };
  const copy = async () => {
    await navigator.clipboard.writeText(area.value);
    toast(t("copied"));
  };
  const remove = async () => {
    await save();
    removed = true;
    await native.remove({ id });
    up();
    toast(t("deleted"), {
      label: t("undo"),
      run: () => void native.restore({ id }).then(() => replace(here())),
    });
  };
  const pin = iconButton("pin", t("pin"), () => {
    n.pinned = !n.pinned;
    pin.setAttribute("aria-pressed", String(n.pinned));
    void native.save({ id, pinned: n.pinned });
  });
  pin.setAttribute("aria-pressed", String(n.pinned));
  const more = async () => {
    const what = await sheet<"tags" | "delete">(t("more"), (close) => [
      h("button", { class: "option", onclick: () => close("tags") }, icon("tag"), t("tags")),
      h(
        "button",
        { class: "option bad", onclick: () => close("delete") },
        icon("trash"),
        t("delete"),
      ),
    ]);
    if (what === "tags") await editTags();
    if (what === "delete") await remove();
  };
  const goOn = h("button", { class: "secondary" }, icon("mic"), t("goOn"));
  goOn.onclick = async () => {
    await save();
    await record(status().langs.includes(n.lang) ? n.lang : status().lang, id);
  };
  const player = n.sound ? await listening(n, area, save) : [];
  return [
    topBar(
      "",
      pin,
      iconButton("share", t("share"), () => void share()),
      iconButton("more", t("more"), () => void more()),
    ),
    h("div", { class: "paper" }, title, info, tags, work, area, ...player),
    h(
      "footer",
      { class: "actions" },
      n.kind !== "file" && goOn,
      h("button", { class: "secondary", onclick: () => void copy() }, icon("copy"), t("copy")),
    ),
  ];
}

/** Playing the recording: the text becomes lines that follow it, and tapping one goes there. */
async function listening(n: Note, area: HTMLElement, save: () => Promise<void>) {
  const { pieces } = await native.pieces({ id: n.id });
  const lines = h("div", { class: "lines", hidden: true });
  const seek = h("input", { type: "range", min: "0", max: "1", step: "0.1", value: "0" });
  seek.setAttribute("aria-label", t("position"));
  const time = h("span", { class: "meta", dir: "ltr" }, duration(0));
  let playing = false;
  let dragging = false;
  let now = -1;
  const failed = () => toast(t("noSound"));
  const start = async (at?: number) => {
    await save();
    await native.play({ id: n.id, at }).catch(failed);
  };
  lines.append(
    ...pieces.map(([from, , text]) =>
      h("button", { dir: "auto", onclick: () => void start(from) }, text.trim()),
    ),
  );
  const show = (on: boolean) => {
    lines.hidden = !on;
    area.hidden = on;
    follow.setAttribute("aria-pressed", String(on));
  };
  const follow = h("button", { class: "chip", onclick: () => show(!!lines.hidden) }, t("follow"));
  const button = iconButton("play", t("play"), () =>
    playing ? void native.pause({}) : void start(),
  );
  listen("playing", (e) => {
    if (e.id && e.id !== n.id) return;
    if (e.playing !== playing) {
      playing = e.playing;
      button.replaceChildren(icon(playing ? "pause" : "play"));
      button.setAttribute("aria-label", t(playing ? "pause" : "play"));
      if (playing && pieces.length) show(true);
    }
    seek.max = String(e.length);
    if (!dragging) seek.value = String(e.at);
    time.textContent = `${duration(e.at)} / ${duration(e.length)}`;
    const i = pieces.filter(([from]) => from <= e.at + 0.05).length - 1;
    if (i === now) return;
    lines.children[now]?.classList.remove("now");
    now = i;
    lines.children[now]?.classList.add("now");
    if (playing) lines.children[now]?.scrollIntoView({ block: "center" });
  });
  seek.oninput = () => {
    dragging = true;
  };
  seek.onchange = () => {
    dragging = false;
    void start(Number(seek.value));
  };
  onLeave(() => native.pause({ stop: true }));
  const player = h("div", { class: "player" }, button, seek, time, pieces.length > 0 && follow);
  const drop = h("button", { class: "text" }, t("dropSound"));
  drop.onclick = async () => {
    const yes = await sheet<boolean>(t("dropSoundAsk"), (close) => [
      h("button", { class: "danger wide", onclick: () => close(true) }, t("dropSound")),
      h("button", { class: "secondary wide", onclick: () => close() }, t("cancel")),
    ]);
    if (!yes) return;
    await native.dropSound({ id: n.id });
    replace(here());
  };
  const size = n.soundSize > 0 && `${Math.max(1, Math.round(n.soundSize / 1e6))} MB`;
  return [lines, player, size && h("div", { class: "size meta" }, h("bdi", {}, size), drop)];
}
