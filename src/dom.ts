type Child = Node | string | false | null | undefined;
type Props<T> = Partial<Omit<T, "style" | "children">> & {
  class?: string;
  aria?: Record<string, string>;
};

/** h("button", { class: "key", onclick }, "text"). Text only ever becomes text nodes, never HTML. */
export function h<K extends keyof HTMLElementTagNameMap>(
  tag: K,
  props: Props<HTMLElementTagNameMap[K]> = {},
  ...children: Child[]
): HTMLElementTagNameMap[K] {
  const el = document.createElement(tag);
  const { class: cls, aria, ...rest } = props;
  if (cls) el.className = cls;
  for (const [k, v] of Object.entries(aria ?? {})) el.setAttribute(`aria-${k}`, v);
  Object.assign(el, rest);
  el.append(...children.filter((c): c is Node | string => !!c));
  return el;
}

const PATHS = {
  mic: "M12 15a3.5 3.5 0 0 0 3.5-3.5v-5a3.5 3.5 0 0 0-7 0v5A3.5 3.5 0 0 0 12 15ZM5.5 11.5a6.5 6.5 0 0 0 13 0M12 18v3",
  file: "M4 10v4M8 6v12M12 3v18M16 7v10M20 10v4",
  keyboard:
    "M4 6h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1ZM7 10h.01M11 10h.01M15 10h.01M17.5 10h.01M8 14h8",
  settings: "M4 7h9M17 7h3M4 17h3M11 17h9M15 4.5v5M9 14.5v5",
  back: "M15 5l-7 7 7 7",
  share: "M12 15V3.5M8 7l4-4 4 4M5 12v7a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-7",
  copy: "M9 9h10a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V10a1 1 0 0 1 1-1ZM16 6V4a1 1 0 0 0-1-1H5a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h0",
  trash: "M4 7h16M9 7V4h6v3M6.5 7l1 13h9l1-13M10 11v5M14 11v5",
  search: "M10.5 17a6.5 6.5 0 1 0 0-13 6.5 6.5 0 0 0 0 13ZM15.5 15.5 20 20",
  check: "M5 12.5l4.5 4.5L19 7.5",
};

export function icon(name: keyof typeof PATHS): SVGSVGElement {
  const ns = "http://www.w3.org/2000/svg";
  const svg = document.createElementNS(ns, "svg");
  svg.setAttribute("viewBox", "0 0 24 24");
  svg.setAttribute("aria-hidden", "true");
  svg.setAttribute("class", `icon icon-${name}`);
  const p = document.createElementNS(ns, "path");
  p.setAttribute("d", PATHS[name]);
  svg.append(p);
  return svg;
}

let hide = 0;
export function toast(text: string, action?: { label: string; run: () => void }): void {
  let box = document.querySelector<HTMLElement>(".toast");
  if (!box) {
    box = h("div", { class: "toast", role: "status" });
    document.body.append(box);
  }
  const el = box;
  el.replaceChildren(
    text,
    ...(action
      ? [
          h("button", {
            textContent: action.label,
            onclick: () => {
              el.classList.remove("show");
              action.run();
            },
          }),
        ]
      : []),
  );
  el.classList.add("show");
  clearTimeout(hide);
  hide = window.setTimeout(() => el.classList.remove("show"), action ? 8000 : 4000);
}

/** A bottom sheet. Resolves with the chosen value, or undefined when dismissed. */
export function sheet<T>(
  title: string,
  body: (close: (v?: T) => void) => Child[],
): Promise<T | undefined> {
  return new Promise((resolve) => {
    let value: T | undefined;
    const d = h("dialog", { class: "sheet" });
    d.setAttribute("aria-label", title);
    const close = (v?: T) => {
      value = v;
      d.close();
    };
    d.append(h("h2", {}, title), ...body(close).filter((c): c is Node | string => !!c));
    d.onclick = (e) => {
      if (e.target === d) d.close();
    };
    d.onclose = () => {
      d.remove();
      resolve(value);
    };
    document.body.append(d);
    d.showModal();
  });
}
