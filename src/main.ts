import "@fontsource/ibm-plex-sans-arabic/400.css";
import "@fontsource/ibm-plex-sans-arabic/600.css";
import "./styles.css";
import { App } from "@capacitor/app";
import { Capacitor } from "@capacitor/core";
import { toast } from "./dom";
import { home } from "./home";
import { initLang, t } from "./i18n";
import { watchJobs } from "./jobs";
import { keyboard } from "./keyboard";
import { native } from "./native";
import { arrived, go, here, leaveScreen, readStatus, replace, up } from "./nav";
import { note } from "./note";
import { recording } from "./record";
import { settings } from "./settings";
import { applyTheme } from "./theme";
import { transcribe } from "./transcribe";

const app = document.querySelector("#app") as HTMLElement;
let visit = 0;
/** Where each screen was scrolled to, for coming back to it. */
const scrolled = new Map<string, number>();
const SCROLLER = ".page, .notes";
let shown = "";

function screen(path: string): Promise<(HTMLElement | false)[]> {
  const [, page, part] = path.split("/");
  if (page === "note" && part) return note(part);
  if (page === "record") return recording();
  if (page === "transcribe") return transcribe();
  if (page === "keyboard") return keyboard(part);
  if (page === "settings") return settings(part);
  return home();
}

async function render() {
  const mine = ++visit;
  const back = arrived();
  const path = here();
  if (shown) scrolled.set(shown, app.querySelector(SCROLLER)?.scrollTop ?? 0);
  const again = shown === path; // drawn anew: a language, a restored backup
  await leaveScreen();
  await readStatus();
  if (mine !== visit) return;
  let content: (HTMLElement | false)[];
  try {
    content = await screen(path);
  } catch (e) {
    console.error(e);
    if (mine === visit && path !== "/") replace("/"); // the note is gone
    return;
  }
  if (mine !== visit) return;
  app.replaceChildren(...content.filter((c) => !!c));
  app.dataset.page = path.split("/")[1] || "home";
  shown = path;
  const at = app.querySelector(SCROLLER);
  if (at && (back || again)) at.scrollTop = scrolled.get(path) ?? 0;
}

/** Android's back: closes what is open, else one screen back, else the app. */
function back() {
  const open = document.querySelector<HTMLDialogElement>("dialog[open]");
  if (open) open.close();
  else if (!up()) void App.exitApp();
}

applyTheme();
initLang();
watchJobs();
if (Capacitor.isNativePlatform()) void App.addListener("backButton", back);
addEventListener("hashchange", () => void render());
void native.addListener("shared", (e) => (e.id ? go(`/note/${e.id}`) : toast(t("openFailed"))));
void native.addListener("setup", () => go("/keyboard"));
void native.status().then((s) => {
  if (s.recording && !location.hash.includes("record")) go("/record");
  else void render();
});
