import { LANG_NAMES, lang, t } from "./i18n";
import type { NoteMeta } from "./native";

// Western digits in Arabic too, as Egyptian phones show them
const locale = () => (lang() === "ar" ? "ar-EG-u-nu-latn" : "en-GB");

export function duration(s: number): string {
  const n = Math.max(0, Math.round(s));
  const pad = (x: number) => String(x).padStart(2, "0");
  const [h, m] = [Math.floor(n / 3600), Math.floor(n / 60) % 60];
  return h ? `${h}:${pad(m)}:${pad(n % 60)}` : `${m}:${pad(n % 60)}`;
}

export function when(time: number, now = Date.now()): string {
  const d = new Date(time);
  if (d.toDateString() === new Date(now).toDateString()) {
    return d.toLocaleTimeString(locale(), { hour: "numeric", minute: "2-digit" });
  }
  const sameYear = d.getFullYear() === new Date(now).getFullYear();
  return d.toLocaleDateString(locale(), {
    day: "numeric",
    month: "short",
    ...(sameYear ? {} : { year: "numeric" }),
  });
}

export const time = (at: number): string =>
  new Date(at).toLocaleTimeString(locale(), { hour: "numeric", minute: "2-digit" });

/** Headings of the list: today, yesterday, the weekday, then the month. */
export function day(at: number, now = Date.now()): string {
  const d = new Date(at);
  const midnight = (x: number) => new Date(x).setHours(0, 0, 0, 0);
  const ago = Math.round((midnight(now) - midnight(at)) / 864e5);
  if (ago <= 0) return t("today");
  if (ago === 1) return t("yesterday");
  if (ago < 7) return d.toLocaleDateString(locale(), { weekday: "long" });
  const sameYear = d.getFullYear() === new Date(now).getFullYear();
  return d.toLocaleDateString(locale(), {
    month: "long",
    ...(sameYear ? {} : { year: "numeric" }),
  });
}

/** The title, or for untitled notes the first few words. */
export function heading(n: NoteMeta): string {
  if (n.title) return n.title;
  const words = (n.preview ?? "").trim().split(/\s+/).filter(Boolean);
  if (!words.length) return t("untitled");
  return (
    words
      .slice(0, 6)
      .join(" ")
      .replace(/[.,،:؛]+$/, "") + (words.length > 6 ? "…" : "")
  );
}

/** What the list shows under the heading, without repeating it. */
export function preview(n: NoteMeta): string {
  const text = (n.preview ?? "").trim();
  return n.title ? text : text.split(/\s+/).slice(6).join(" ");
}

export const langName = (l: string): string => LANG_NAMES[l] ?? "";

/** The direction of the first letter; what a text area can't work out while empty comes from the note's language. */
export function direction(text: string, fallback: string): "rtl" | "ltr" {
  const c = /\p{L}/u.exec(text)?.[0];
  if (!c) return fallback === "ar" ? "rtl" : "ltr";
  return /[\u0590-\u08FF\uFB1D-\uFEFC]/.test(c) ? "rtl" : "ltr";
}
