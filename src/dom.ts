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
  pin: "M9 4h6l-1 6 3 3v2H7v-2l3-3ZM12 15v5",
  tag: "M4 5v6l9 9 7-7-9-9H5a1 1 0 0 0-1 1ZM8.5 8.5h.01",
  play: "M8 5.5v13l10.5-6.5Z",
  pause: "M8.5 6v12M15.5 6v12",
  pencil: "M5 19l1-4L16 5l3 3L9 18ZM14 7l3 3",
  more: "M12 5.5h.01M12 12h.01M12 18.5h.01",
  next: "M9 5l7 7-7 7",
  out: "M9 5h10v10M19 5 6 18",
  letters:
    "M4 18 8.5 6h1L14 18M5.6 14h6.8M20 11v7M20 14.5a2.7 3.5 0 1 1-5.4 0 2.7 3.5 0 0 1 5.4 0Z",
  phrases:
    "M5 5h14a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-7l-5 4v-4H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1ZM8 9h8M8 12.5h5",
  theme:
    "M12 4a8 8 0 1 0 0 16c1.5 0 1.8-1.1 1.2-2-.8-1.2 0-2.5 1.4-2.5H17a3 3 0 0 0 3-3C20 7.500 16.400 4 12 4ZM8 11h.01M11 7.800h.01M15 8.500h.01",
  tools: "M4 5h6v6H4ZM14 5h6v6h-6ZM4 15h6v4H4ZM14 15h6v4h-6Z",
  memory: "M12 7v5l3 2M4.500 12a7.500 7.500 0 1 0 2.300-5.400L4.500 9M4.500 4.500V9H9",
  backup: "M5 14v5h14v-5M12 4v11M8 11l4 4 4-4",
  info: "M12 20a8 8 0 1 0 0-16 8 8 0 0 0 0 16ZM12 11v5M12 8h.01",
  site: "M12 20a8 8 0 1 0 0-16 8 8 0 0 0 0 16ZM4 12h16M12 4c5 5 5 11 0 16M12 4c-5 5-5 11 0 16",
  source: "M8.500 7 4 12l4.500 5M15.500 7 20 12l-4.500 5",
  lock: "M6 11h12v9H6ZM8.500 11V8a3.500 3.500 0 0 1 7 0v3",
  mail: "M4 6h16v12H4ZM4 7l8 6 8-6",
  up: "M6 14l6-6 6 6",
  down: "M6 10l6 6 6-6",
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
