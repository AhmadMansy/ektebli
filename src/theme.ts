import { Capacitor, SystemBars, SystemBarsStyle } from "@capacitor/core";
import { native } from "./native";

export const THEMES = ["auto", "light", "dark"] as const;
export type Theme = (typeof THEMES)[number];

export function theme(): Theme {
  const saved = localStorage.getItem("theme") as Theme;
  return THEMES.includes(saved) ? saved : "auto";
}

/** The colours are light-dark() pairs, so the colour scheme decides them all. */
export function applyTheme(next = theme()) {
  if (next === "auto") localStorage.removeItem("theme");
  else localStorage.setItem("theme", next);
  document.documentElement.dataset.theme = next;
  if (!Capacitor.isNativePlatform()) return;
  // named after the background: "dark" means light icons
  const style = {
    auto: SystemBarsStyle.Default,
    light: SystemBarsStyle.Light,
    dark: SystemBarsStyle.Dark,
  };
  // the bars take their colour from the theme, so that goes first
  void native.look({ theme: next }).then(() => SystemBars.setStyle({ style: style[next] }));
}
