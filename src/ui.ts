import { h, icon, toast } from "./dom";
import { langName } from "./format";
import { type Key, lang, t } from "./i18n";
import { progressText } from "./jobs";
import { type NoteMeta, native } from "./native";
import { up } from "./nav";

export type Icon = Parameters<typeof icon>[0];

export function iconButton(name: Icon, label: string, onclick: () => void) {
  return h("button", { class: "icon-button", title: label, aria: { label }, onclick }, icon(name));
}

export function topBar(title: string, ...actions: HTMLElement[]) {
  return h("header", {}, iconButton("back", t("back"), up), h("h1", {}, title), ...actions);
}

export function needMic() {
  toast(t("noMic"), { label: t("openSettings"), run: () => void native.appSettings() });
}

export function stateLabel(n: NoteMeta): string {
  if (n.state === "QUEUED") return t("queued");
  if (n.state === "WORKING") return progressText(n.id);
  if (n.state === "STOPPED") return t("stopped");
  if (n.state === "ERROR") return t(n.error ?? "unreadable");
  return "";
}

/** Small facts side by side, each on its own, so mixed directions keep their order. */
export function facts(...parts: (string | false | undefined)[]) {
  return parts.filter((p) => !!p).map((p) => h("bdi", {}, p as string));
}

export function chips(
  options: string[],
  value: () => string,
  pick: (l: string) => void,
  name?: (l: string) => string,
) {
  const box = h("div", { class: "chips", role: "group" });
  const draw = () =>
    box.replaceChildren(
      ...options.map((l) =>
        h(
          "button",
          {
            class: "chip",
            lang: name || l === "auto" ? lang() : l,
            aria: { pressed: String(l === value()) },
            onclick: () => {
              pick(l);
              draw();
            },
          },
          name ? name(l) : l === "auto" ? t("auto") : langName(l),
        ),
      ),
    );
  draw();
  return box;
}

export const NOTE_ICONS: Record<NoteMeta["kind"], Icon> = {
  voice: "mic",
  file: "file",
  text: "pencil",
};

/** A line that opens a screen, with what is chosen there now. */
export function row(name: Icon, title: string, href: string, value?: string | false) {
  const outside = href.startsWith("http") || href.startsWith("mailto:");
  return h(
    "a",
    { class: "row", href, ...(outside ? { target: "_blank", rel: "noopener" } : {}) },
    icon(name),
    h("span", {}, title),
    value && h("small", {}, value),
    icon(outside ? "out" : "next"),
  );
}

export function check(title: Key, note: Key | undefined, on: boolean, set: (on: boolean) => void) {
  const box = h("input", { type: "checkbox", checked: on });
  box.onchange = () => set(box.checked);
  return h("label", {}, h("span", {}, t(title), note && h("small", {}, t(note))), box);
}

export const group = (title: Key | "", ...children: (HTMLElement | false)[]) =>
  h("section", {}, title && h("h2", {}, t(title)), h("div", { class: "card" }, ...children));
