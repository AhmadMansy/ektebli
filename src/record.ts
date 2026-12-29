import { h, toast } from "./dom";
import { direction } from "./format";
import { t } from "./i18n";
import { native } from "./native";
import { go, listen, readStatus, replace, status, up, whenVisible } from "./nav";
import { chips, needMic, topBar } from "./ui";

/** The note that the recording adds to, if it isn't a new one. */
let goingOn = "";

export async function record(l = status().lang, id?: string) {
  try {
    await native.record({ lang: l, id });
    goingOn = id ?? "";
    status().lang = l;
    go("/record");
  } catch {
    needMic();
  }
}

export async function recording() {
  const now = await readStatus();
  const id = now.recording;
  const fixed = h("span", {});
  const wet = h("mark", {}); // still being heard: like fresh marker ink
  const text = h("div", { class: "live", aria: { live: "off" } }, h("p", {}, fixed, wet));
  const prompt = h("p", { class: "prompt" }, t("speak"));
  const mic = h("div", { class: "meter" });
  let switching = "";
  let finished = false;
  let before = ""; // what the note already had, when we go on with one

  if (id) {
    const n = await native.get({ id });
    before = goingOn === id ? n.text : "";
    fixed.textContent = n.text;
    now.lang = n.lang;
  }
  text.dir = direction(fixed.textContent ?? "", now.lang);
  const draw = () => {
    const any = !!(fixed.textContent || wet.textContent);
    const said = (fixed.textContent ?? "") !== before || !!wet.textContent;
    prompt.hidden = any;
    langs.classList.toggle("locked", said);
    for (const b of langs.querySelectorAll("button")) b.disabled = said;
    if (any) text.dir = direction((fixed.textContent ?? "") + wet.textContent, now.lang);
    text.scrollTop = text.scrollHeight;
  };
  const langs = chips(
    now.langs,
    () => now.lang,
    (l) => {
      if (l === now.lang) return;
      switching = l; // nothing said yet: start again in the other language
      now.lang = l;
      void native.stopRecording();
    },
  );

  const muted = h("p", { class: "muted", role: "alert", hidden: true }, t("micMuted"));
  listen("muted", (e) => {
    muted.hidden = !e.muted;
  });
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
      void native.record({ lang: l, id: e.kept ? e.id : undefined }).catch(needMic);
      return;
    }
    finished = true;
    if (e.error) toast(t("recordError"));
    else if (e.empty) toast(t(e.kept ? "nothingAdded" : "nothingHeard"));
    if (goingOn === e.id)
      up(); // the note is the screen before this one
    else if (e.empty && !e.kept) replace("/");
    else replace(`/note/${e.id}`);
  });
  whenVisible(async () => {
    // it can end while we are away (from the notification)
    if (!finished && !switching && !(await native.status()).recording) up();
  });

  const done = h("button", { class: "stop", aria: { label: t("done") } }, h("i", {}));
  done.onclick = () => {
    done.disabled = true;
    hint.textContent = t("finishing");
    void native.stopRecording();
  };
  const hint = h("span", {}, t("done"));
  draw();
  return [
    topBar(t(goingOn && goingOn === id ? "goOn" : "record")),
    h("div", { class: "record" }, langs, muted, prompt, text, h("footer", {}, mic, done, hint)),
  ];
}
