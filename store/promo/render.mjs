// node render.mjs <folder for frames> [from] [to] (LONG=1: the long film): every frame as a JPEG, and events.json for sound.py
import { chromium } from "@playwright/test"; import { mkdirSync, writeFileSync } from "node:fs"; import { join } from "node:path";
const [dir, from = 0, to = 1e9] = process.argv.slice(2), FPS = 60, WORKERS = 8; mkdirSync(dir, { recursive: true });
const b = await chromium.launch({ channel: "msedge", args: ["--allow-file-access-from-files"] }), page = "file:///" + join(import.meta.dirname, "index.html").replaceAll("\\", "/") + (process.env.LONG ? "#long" : "");
const open = async () => { const p = await (await b.newContext()).newPage(); p.on("pageerror", (e) => { console.log(e.message); process.exit(1); }); await p.goto(page); await p.evaluate(() => ready); return p; };
const pages = await Promise.all(Array.from({ length: WORKERS }, open)), info = await pages[0].evaluate(() => ({ length: LENGTH, sounds: SOUNDS })); writeFileSync(join(dir, "events.json"), JSON.stringify(info));
let next = +from; const last = Math.min(+to, Math.round(info.length * FPS)), t0 = Date.now();
await Promise.all(pages.map(async (p) => { while (next < last) { const a = next, z = (next = Math.min(last, next + 6)); const all = await p.evaluate(async ([a, z, f]) => { const o = []; for (let i = a; i < z; i++) o.push(await jpeg(i / f, 4)); return o; }, [a, z, FPS]); all.forEach((s, i) => writeFileSync(join(dir, String(a + i).padStart(5, "0") + ".jpg"), Buffer.from(s, "base64"))); } }));
console.log(last - from, "frames", ((Date.now() - t0) / 1000).toFixed(1) + " s"); await b.close();
