// Google Play pictures: `pnpm build`, then `node scripts/store-shots.mjs`. Writes store/graphics/<language>/.
// App screens come from the built UI with sample notes; the keyboard ones are real screenshots from the emulator,
// kept in store/keyboard/<language>-{type,clips}.png.
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { chromium } from "@playwright/test";
import { preview } from "vite";

const root = join(import.meta.dirname, "..");
const b64 = (f, type) => `data:${type};base64,${readFileSync(join(root, f)).toString("base64")}`;
const font = (set, w) =>
  `@font-face{font-family:Plex;font-weight:${w};src:url(${b64(`node_modules/@fontsource/ibm-plex-sans-arabic/files/ibm-plex-sans-arabic-${set}-${w}-normal.woff2`, "font/woff2")});${set === "latin" ? "unicode-range:U+0000-00FF,U+2000-206F" : "unicode-range:U+0600-06FF,U+FE70-FEFF"}}`;
const fonts = ["latin", "arabic"].flatMap((s) => [font(s, 500), font(s, 700)]).join("");

const TEXT = {
  ar: {
    dir: "rtl",
    app: "اكتبلي",
    slogan: "تكلّم، وهو يكتب",
    sub: "ملاحظات صوتية وتفريغ ولوحة مفاتيح، بدون إنترنت",
    shots: [
      "تكلّم، وهو يكتب",
      "حوّل التسجيلات إلى نص",
      "لوحة مفاتيح كاملة",
      "ما نسخته لا يضيع",
      "ترتيب الحروف الذي تعرفه",
      "كل شيء يبقى على هاتفك",
    ],
    follow: "تشغيل",
    said: "فكرة للرحلة القادمة: نبدأ من الإسكندرية، ثم نزور العلمين ومطروح",
    first: "أحتاج أن أمر على الصيدلية قبل العودة، وأن أتصل بالطبيب لتأكيد الموعد.",
    title: "محاضرة - تاريخ الخط العربي",
    tag: "دراسة",
    second:
      "نبدأ اليوم بالخط الكوفي، وهو من أقدم الخطوط العربية.\\n\\nثم ننتقل إلى خط النسخ، وهو الأقرب إلى حروف الكتب التي نقرؤها اليوم.",
    third: "أفكار للعرض: نبدأ بالتجربة، ولا تزيد الشرائح على عشر.",
  },
  "en-US": {
    dir: "ltr",
    app: "Ektebli",
    slogan: "You talk, it writes",
    sub: "Voice notes, transcription and a keyboard, all offline",
    shots: [
      "You talk, it writes",
      "Turn recordings into text",
      "A full keyboard",
      "Find what you copied",
      "The Arabic layout you know",
      "It all stays on your phone",
    ],
    follow: "Play",
    said: "An idea for the next trip: start in Alexandria, then visit Alamein and Matrouh",
    first: "Stop by the pharmacy on the way home, and call the doctor to confirm the appointment.",
    title: "Lecture: Arabic calligraphy",
    tag: "Study",
    second:
      "We start today with Kufic, one of the oldest Arabic scripts.\\n\\nThen we move on to Naskh, the closest to the letters in the books we read today.",
    third: "Ideas for the talk: start with the demo, keep the slides under ten.",
  },
};
// what the demo says -> what the pictures say
const swap = (js, t) => {
  const from = {
    "فكرة للتطبيق الجديد: نخلي المستخدم يتكلم، والكلام يتكتب لوحده": t.said,
    "محتاج أعدي على الصيدلية قبل ما أروح، وأكلم أحمد عشان معاد بكرة.": t.first,
    "الأيام - الفصل الأول": t.title,
    كتب: t.tag,
    "Ideas for the talk: start with the demo, keep the slides under ten.": t.third,
  };
  let out = js;
  for (const [a, b] of Object.entries(from)) {
    const hit = [`\`${a}\``, `"${a}"`].find((q) => out.includes(q));
    if (!hit) throw new Error(`not in the demo any more: ${a}`);
    out = out.replace(hit, `\`${b}\``);
  }
  const long = /لا يذكر لهذا اليوم[\s\S]*?ذلك تقريبا\./;
  if (!long.test(out)) throw new Error("the demo's book is gone");
  out = out.replace(long, t.second);
  // English notes are read left to right
  if (t.dir === "rtl") return out;
  const chosen = "lang:`ar`,langs:[`ar`,`en`]";
  if (!out.includes(chosen)) throw new Error("the demo's languages changed");
  return out
    .replaceAll("lang:`ar`,state:`DONE`", "lang:`en`,state:`DONE`")
    .replace(chosen, "lang:`en`,langs:[`en`,`ar`]");
};

const server = await preview({ root, preview: { port: 4390, strictPort: true } });
const browser = await chromium.launch({ channel: "chromium" });

async function screens(lang, t) {
  const ui = lang === "ar" ? "ar" : "en";
  const page = await browser.newPage({
    viewport: { width: 360, height: 720 },
    deviceScaleFactor: 3,
  });
  await page.route("**/assets/*.js", async (r) => {
    const res = await r.fetch();
    const js = await res.text();
    await r.fulfill({ response: res, body: js.includes("نخلي المستخدم") ? swap(js, t) : js });
  });
  await page.addInitScript((l) => localStorage.setItem("ui", l), ui);
  const go = async (hash) => {
    await page.goto("about:blank");
    await page.goto(`http://localhost:4390/${hash}`);
    await page.waitForTimeout(400);
  };
  const snap = async () => `data:image/png;base64,${(await page.screenshot()).toString("base64")}`;
  await go("");
  const home = await snap();
  await page.locator(".dock .mic").click();
  await page.waitForTimeout(4600);
  const record = await snap();
  await go("#/note/2");
  await page.getByRole("button", { name: t.follow, exact: true }).click();
  await page.waitForTimeout(900);
  const file = await snap();
  await go("#/keyboard/letters");
  const letters = await snap();
  await page.close();
  const kb = (n) => b64(`store/keyboard/${lang}-${n}.png`, "image/png");
  return [record, file, kb("type"), kb("clips"), letters, home];
}

const base = `${fonts}*{box-sizing:border-box;margin:0}body{font-family:Plex;color:#fff;background:#2346e0;overflow:hidden}
.mark{display:inline;background:linear-gradient(#ffde4d,#ffde4d) no-repeat 0 82%/100% 42%;padding:0 .18em;color:#16203a}`;
async function draw(file, w, h, html) {
  const page = await browser.newPage({ viewport: { width: w, height: h } });
  await page.setContent(html);
  await page.evaluate(() => document.fonts.ready);
  // no alpha: Google Play refuses it for these
  writeFileSync(file, await page.screenshot());
  await page.close();
}

for (const [lang, t] of Object.entries(TEXT)) {
  const out = join(root, "store/graphics", lang);
  mkdirSync(join(out, "phoneScreenshots"), { recursive: true });
  const pics = await screens(lang, t);
  const names = ["record", "file", "keyboard", "copied", "layouts", "private"];
  // `node scripts/store-shots.mjs <folder>`: the bare screens too, for the website
  if (process.argv[2])
    pics.forEach((p, i) => {
      writeFileSync(
        join(process.argv[2], `${lang}-${names[i]}.png`),
        Buffer.from(p.split(",")[1], "base64"),
      );
    });
  await Promise.all(
    pics.map((p, i) =>
      draw(
        join(out, "phoneScreenshots", `${i + 1}-${names[i]}.png`),
        1080,
        2160,
        `<html dir="${t.dir}"><style>${base}
h1{height:400px;display:flex;align-items:center;justify-content:center;text-align:center;text-wrap:balance;font-size:84px;line-height:1.25;padding:20px 60px 0;font-weight:700}
.phone{width:880px;height:1724px;margin:0 auto;border:14px solid #16203a;border-radius:84px;overflow:hidden;background:#16203a}
.phone img{width:100%;display:block}</style><h1><span>${t.shots[i]}</span></h1><div class="phone"><img src="${p}"></div></html>`,
      ),
    ),
  );
  await draw(
    join(out, "featureGraphic.png"),
    1024,
    500,
    `<html dir="${t.dir}"><style>${base}body{background:#f3f5fb;color:#16203a;height:500px;display:flex;align-items:center;gap:56px;padding:0 72px}
img{width:216px;border-radius:48px}h1{font-size:92px;line-height:1.35;font-weight:700}p{font-size:44px;font-weight:700}small{display:block;font-size:25px;font-weight:500;color:#4d5878;margin-top:10px}</style>
<img src="${b64("store/icon.png", "image/png")}"><div><h1><span class="mark">${t.app}</span></h1><p>${t.slogan}</p><small>${t.sub}</small></div></html>`,
  );
  writeFileSync(join(out, "icon.png"), readFileSync(join(root, "store/icon.png")));
  console.log(lang, "ok");
}
await browser.close();
await server.close();
