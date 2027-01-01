// The film: every scene is a function of time, so any frame can be drawn on its own. Sounds are listed beside the
// pictures they belong to (S) and mixed by sound.py.
ICONS.wave = { w: 24, h: 24, p: [{ d: "M4,10V14M8,6V18M12,3V21M16,7V17M20,10V14", s: 1, sw: 2 }] };
const SW = 1080, SH = 1350, INK = "#16213a", YEL = "#ffe04a", BLUE = "#2346e0";
const out = (x) => 1 - (1 - clamp(x)) ** 4, inn = (x) => clamp(x) ** 3, io = (x) => ((x = clamp(x)) < 0.5 ? 4 * x ** 3 : 1 - (-2 * x + 2) ** 3 / 2);
const spring = (x) => (x <= 0 ? 0 : x > 1.2 ? 1 : 1 - Math.exp(-7 * x) * Math.cos(12 * x));
const at = (t, a, d) => clamp((t - a) / d);
const pulse = (t, a, d = 0.16) => (t < a || t > a + d ? 0 : Math.sin((Math.PI * (t - a)) / d) ** 0.6);
const rnd = (n) => { const x = Math.sin(n * 127.1 + 311.7) * 43758.5453; return x - Math.floor(x); };
const inkOn = (bg) => (lum(hex(bg)) > 0.32 ? INK : "#ffffff");
/** The long film (index.html#long): the same scenes, slower, waiting for a narrator. */
const LONG = location.hash === "#long";
/** Seconds since the scene began, also while it waits: for what should never stand still. */
let live = 0;
const SOUNDS = [];
const S = (t, name, gain = 1, o = {}) => SOUNDS.push({ scene: SCENES.length, t, name, gain, ...o });

// ---- pieces
const P = (c, s, x, y, size, color, o = {}) => mid(c, s, x, y, size, color, { weight: 700, font: "Plex", ...o });
const width = (c, s, size, weight = 700, font = "Plex") => { c.font = `${weight} ${size}px ${font}`; c.direction = isAr(s) ? "rtl" : "ltr"; return c.measureText(s).width; };
/** Big words that land one after another. [like this] gets the marker. Gone at t1. */
function title(c, t, lines, { y = 118, size = 96, color = "#fff", mark = YEL, on = INK, t0 = 0.05, t1 = 99, step = 0.07, lh = 1.42, cx = SW / 2, max = 1000 } = {}) {
  const leave = inn(at(t, t1, 0.16)); if (leave >= 1 || t < t0) return;
  c.save(); c.globalAlpha *= 1 - leave; c.translate(0, -60 * leave); let n = 0;
  lines.forEach((line, r) => {
    const words = []; let m = false; for (const w of line.split(" ")) { if (w[0] === "[") m = true; words.push({ w: w.replace(/[[\]]/g, ""), m }); if (w.at(-1) === "]") m = false; }
    let z = size, sp, ws; for (;;) { sp = z * 0.27; ws = words.map((o) => width(c, o.w, z)); if (ws.reduce((a, b) => a + b + sp, -sp) <= max) break; z -= 2; }
    let x = cx + ws.reduce((a, b) => a + b + sp, -sp) / 2; const yy = y + r * size * lh;
    let run = null; const spots = words.map((o, i) => { const s = { ...o, x, w0: ws[i], t: t0 + n++ * step }; x -= ws[i] + sp; if (o.m) { if (run) run.x0 = s.x - s.w0; else run = s.run = { x0: s.x - s.w0 }; } else run = null; return s; });
    for (const s of spots) if (s.run) { const k = out(at(t, s.t + 0.04, 0.3)), a = s.x + z * 0.16, b = s.run.x0 - z * 0.16; if (k > 0) { c.save(); c.translate((a + b) / 2, yy); c.rotate(-0.012); rr(c, a - (a - b) * k - (a + b) / 2, -z * 0.62, (a - b) * k, z * 1.3, z * 0.16); c.fillStyle = mark; c.fill(); c.restore(); } }
    for (const s of spots) { const k = at(t, s.t, 0.45); if (k <= 0) continue; const q = spring(k * 1.1); c.save(); c.globalAlpha *= clamp(k * 5); c.translate(s.x - s.w0 / 2, yy + (1 - q) * 70); c.scale(0.8 + 0.2 * q, 0.8 + 0.2 * q); P(c, s.w, 0, 0, z, s.m ? on : color); c.restore(); }
  });
  c.restore();
}
function pill(c, s, x, y, { size = 40, bg = "#fff", color = INK, ic, k = 1, rot = 0, pad = 0.75, emo } = {}) {
  if (k <= 0) return 0; const w = width(c, s, size) + (ic || emo ? size * 1.45 : 0) + size * pad * 2, h = size * 1.95;
  c.save(); c.globalAlpha *= clamp(k * 2); c.translate(x, y); c.rotate(rot * (2 - k)); c.scale(k, k); shade(c, -w / 2, -h / 2, w, h, h / 2, 26, 10, 0.2); rr(c, -w / 2, -h / 2, w, h, h / 2); c.fillStyle = bg; c.fill(); c.shadowColor = "transparent";
  P(c, s, ic || emo ? -size * 0.72 : 0, 0, size, color); if (ic) icon(c, ic, w / 2 - size * 1.3, 0, size * 0.62, color); c.restore(); return w;
}
/** The app's text field. sel: words chosen from `from` on, wet: words still being heard. */
function field(c, t, s, { y = 372, h = 150, size = 54, cursor = true, sel, wet, k = 1, hint, dy = 0 } = {}) {
  c.save(); c.globalAlpha *= clamp(k * 1.5); c.translate(SW / 2, y + h / 2); c.scale(0.94 + 0.06 * k, 0.94 + 0.06 * k); c.translate(-SW / 2, -y - h / 2);
  shade(c, 40, y, 1000, h, 40, 40, 16, 0.2); rr(c, 40, y, 1000, h, 40); c.fillStyle = "#fff"; c.fill(); c.shadowColor = "transparent";
  const right = 1040 - 44, room = 1000 - 88, f = (q) => width(c, q, size, 500), lines = [""]; for (const w of s.split(/(?<= )/)) { if (f(lines.at(-1) + w.trimEnd()) > room) lines.push(w); else lines[lines.length - 1] += w; }
  const lh = size * 1.55; let done = 0, y0 = y + h / 2 + dy - ((lines.length - 1) * lh) / 2;
  const paint = (from, col) => { let d = 0; lines.forEach((l, i) => { const a = Math.max(0, from - d); d += l.length; if (a >= l.length && l.length) return; const xa = right - f(l.slice(0, a)), xb = right - f(l); rr(c, xb - 6, y0 + i * lh - size * 0.68, xa - xb + 12, size * 1.4, 10); c.fillStyle = col; c.fill(); }); };
  if (wet != null && wet < s.length) paint(wet, YEL); if (sel != null && sel < s.length) paint(sel, "#b9c6ff");
  const ltr = s && !isAr(s);
  lines.forEach((l, i) => P(c, l, ltr ? 84 : right, y0 + i * lh, size, INK, { weight: 500, align: ltr ? "left" : "right" }));
  if (!s && hint) P(c, hint, right - 14, y0, size, "#9aa3b8", { weight: 500, align: "right" });
  if (cursor !== false && (live * 1.6) % 1 < 0.62) { const l = lines.at(-1), cut = typeof cursor === "number" ? l.slice(0, cursor) : l; c.fillStyle = BLUE; c.fillRect((ltr ? 84 + f(cut) : right - f(cut)) - 3, y0 + (lines.length - 1) * lh - size * 0.68, 5, size * 1.36); }
  c.restore();
}
function finger(c, x, y, k) { if (k <= 0.01) return; c.save(); c.globalAlpha *= clamp(k); const r = 46 * (1.35 - 0.35 * k); c.beginPath(); c.arc(x, y, r, 0, 7); c.fillStyle = "rgba(255,255,255,.5)"; c.shadowColor = "#0006"; c.shadowBlur = 20; c.fill(); c.lineWidth = 5; c.strokeStyle = "rgba(22,33,58,.65)"; c.stroke(); c.restore(); }
/** Keys pressed one by one: what is written, and which key is down. */
function typing(s, t0, dt, sound = true) {
  const keys = [...s]; if (sound) keys.forEach((ch, i) => S(t0 + i * dt, ch === " " ? "space" : "key", 0.8, { n: i }));
  return { end: t0 + keys.length * dt, text: (t) => keys.slice(0, clamp(Math.floor((t - t0) / dt + 1), 0, keys.length)).join(""), press: (t) => Object.fromEntries(keys.flatMap((ch, i) => { const p = pulse(t, t0 + i * dt - 0.03, 0.17); return p > 0 ? [[ch === " " ? "SPACE" : ch, p]] : []; })) };
}
const KX = 40, KY = 575;
const SHOTS = {}; const shot = (n) => SHOTS[n];
function phone(c, x, y, w, pic, { k = 1, rot = 0, next, nk = 0 } = {}) {
  const b = 16, h = w * 2; c.save(); c.translate(x + w / 2, y + h / 2 + (1 - k) * 900); c.rotate(rot + (1 - k) * 0.15); c.translate(-w / 2, -h / 2); shade(c, -b, -b, w + 2 * b, h + 2 * b, 74, 70, 30, 0.33); rr(c, -b, -b, w + 2 * b, h + 2 * b, 74); c.fillStyle = INK; c.fill(); c.shadowColor = "transparent"; rr(c, 0, 0, w, h, 60); c.clip();
  c.drawImage(shot(pic), 0, 0, w, h); if (next && nk > 0) { c.fillStyle = `rgba(22,33,58,${0.25 * nk})`; c.fillRect(0, 0, w, h); c.drawImage(shot(next), -w * (1 - io(nk)), 0, w, h); } c.restore();
}

// ---- scenes
const SCENES = [];
/** [make] runs once, lists the sounds and gives the drawing. Scenes with `kb` share the one keyboard. */
function scene(d, bg, make, o = {}) { const m = make(d); SCENES.push({ d, bg, ...o, ...m }); }
const kbScene = (d, bg, skin, make, o) => scene(d, bg, (D) => { if (o?.hush !== 1) S(0, "whoosh", 0.55); return { kb: true, skin, ...make(D) }; }, o);
const look = (bg) => (lum(hex(bg)) > 0.32 ? { color: INK, mark: INK, on: lum(hex(bg)) > 0.6 ? YEL : "#fff" } : { color: "#fff", mark: YEL, on: INK });
const ghosts = (c, t, bg, set, seed = 0) => { c.save(); c.globalAlpha = 0.07; [...set].forEach((ch, i) => { const z = 420 + 260 * rnd(seed + i), x = SW * (0.1 + 0.8 * rnd(seed + i + 9)) + Math.sin(live * 0.5 + i) * 30, y = SH * ((i + 0.5) / set.length) - live * (30 + 40 * rnd(i + seed + 3)); c.save(); c.translate(x, y); c.rotate((rnd(seed + i + 5) - 0.5) * 0.7 + live * 0.03); P(c, ch, 0, 0, z, inkOn(bg)); c.restore(); }); c.restore(); };

// 1. don't type: talk
scene(1.25, "#0e1320", () => {
  S(0.02, "slam", 0.9); S(0.3, "slam", 1); S(0.78, "strike", 0.9); S(1.1, "whoosh", 1); S(1.27, "boom", 1);
  const L = [..."ضصثقفغعهخحجشسيبلاتنمك"];
  return { draw(c, t) {
    L.forEach((ch, i) => { const k = t * (0.6 + rnd(i)) + rnd(i + 40) * 1.4, x = rnd(i + 7) * SW, y = ((k * 620) % 1700) - 180; c.save(); c.translate(x, y); c.rotate(rnd(i) * 6 + t * (rnd(i + 2) - 0.5) * 3); const q = 64 + 60 * rnd(i + 3); rr(c, -q, -q, 2 * q, 2 * q, 26); c.fillStyle = "#1c2437"; c.fill(); P(c, ch, 0, 0, q * 1.05, "#54607d", { font: "KB", weight: 400 }); c.restore(); });
    const go = (s, a, y) => { const k = at(t, a, 0.16); if (k > 0) { c.save(); c.translate(SW / 2, y); const z = lerp(2.3, 1, out(k)); c.scale(z, z); c.globalAlpha = clamp(k * 3); P(c, s, 0, 0, 290, "#fff"); c.restore(); } };
    go("لا", 0, 490); go("تكتب", 0.28, 830);
    const k = out(at(t, 0.76, 0.2)); if (k > 0) { c.save(); c.translate(SW / 2, 860); c.rotate(-0.06); c.fillStyle = "#ff5a4a"; rr(c, 400 - 800 * k, -22, 800 * k, 44, 22); c.fill(); c.restore(); }
  } };
});
scene(0.95, BLUE, () => ({ from: [SW / 2, 860], draw(c, t) { const k = spring(t * 1.3), z = lerp(0.4, 1, k); for (let i = 0; i < 3; i++) { const r = (live * 1.1 + i / 3) % 1; c.beginPath(); c.arc(SW / 2, 700, 300 + r * 620, 0, 7); c.lineWidth = 26 * (1 - r); c.strokeStyle = `rgba(255,224,74,${0.8 * (1 - r)})`; c.stroke(); } c.save(); c.translate(SW / 2, 700); c.scale(z, z); rr(c, -430, -215, 860, 440, 60); c.fillStyle = YEL; c.rotate(-0.03); c.fill(); P(c, "تكلّم", 0, 0, 330, INK); c.restore(); } }));

// 2. voice, with what the engine really heard in voice.wav and when
const HEARD = [[0.72, "سأصل بعد"], [1.05, "سأصل بعد 10"], [1.35, "سأصل بعد 10 دقائق"], [2.35, "سأصل بعد 10 دقائق، هل أحضر"], [2.65, "سأصل بعد 10 دقائق، هل أحضر معي"], [3.15, "سأصل بعد 10 دقائق، هل أحضر معي القهوة"], [4.15, "سأصل بعد 10 دقائق، هل أحضر معي القهوة؟"]];
const LOUD = [0.07,0.23,0.35,0.21,0.29,0.21,0.24,0.25,0.24,0.17,0.29,0.27,0.39,0.27,0.38,0.33,0.15,0.27,0.26,0.28,0.18,0.07,0.26,0.28,0.17,0.14,0.16,0.1,0.2,0.24,0.08,0.12,0.38,0.24,0.11,0.29,0.19,0.03,0.04,0.08,0.26,0.3,0.26,0.19,0.16,0.16,0.11,0.01,0,0.05,0.02,0,0,0,0,0,0,0,0,0,0.04,0.24,0.31,0.23,0.32,0.34,0.07,0.07,0.03,0.17,0.37,0.29,0.38,0.36,0.37,0.39,0.29,0.17,0.14,0.24,0.2,0.14,0.01,0,0.13,0.29,0.15,0.1,0.19,0.31,0.33,0.22,0.19,0.04,0,0,0,0,0,0,0.06,0.27,0.24,0.29,0.35,0.34,0.3,0.4,0.34,0.25,0.01,0.1,0.24,0.22,0.15,0.01,0.12,0.18,0.03,0.05,0.05,0.21,0.22,0.15,0.13,0.12,0.07,0];
kbScene(6.5, BLUE, "dark", () => {
  const V = 0.95; S(0.1, "rise", 0.5); S(0.55, "toggle", 1); S(V - 0.12, "recon", 0.8); S(V, "VOICE", 1); HEARD.forEach(([q], i) => S(V + q, i === 6 ? "ding" : "pop", i === 6 ? 0.9 : 0.35, { n: i })); S(V + 4.15, "recoff", 0.5); S(5.25, "marker", 0.7); S(5.3, "boom", 0.5);
  const level = (t) => { const i = (t - V) * 30; let a = 0; for (let j = 0; j < 4; j++) a += LOUD[Math.floor(i) - j] ?? 0; return i < 0 ? 0 : clamp(a / 1.1); };
  return { ky: 618, rise: 1, lay: () => ["voice", "voice", 1], st: (t) => ({ tool: 5, panel: { voice: { on: t > V - 0.12 && t < V + 4.25, level: level(t), status: t > V + 4.25 ? "اضغط وتكلّم" : "تكلّم الآن" } } }),
    draw(c, t) {
      title(c, t, ["اكتب بصوتك", "[بدون إنترنت]"], { t0: 0.1, t1: 5.15, y: 88, size: 88 }); title(c, t, ["لا خادم، ولا انتظار", "[كل شيء على هاتفك]"], { t0: 5.25, y: 88, size: 88 });
      const k = spring(at(t, 0.3, 0.6)), on = out(at(t, 0.55, 0.18)); if (k > 0) { c.save(); c.translate(SW / 2, 335); c.scale(k, k); rr(c, -260, -42, 520, 84, 42); c.fillStyle = "#16309f"; c.fill(); P(c, "✈", 210, 2, 44, "#fff", { font: "Segoe UI Symbol", weight: 400 }); P(c, "وضع الطيران", 55, 0, 42, "#fff"); rr(c, -236, -26, 100, 52, 26); c.fillStyle = on > 0.5 ? YEL : "#5a6bb5"; c.fill(); c.beginPath(); c.arc(lerp(-210, -162, on), 0, 20, 0, 7); c.fillStyle = on > 0.5 ? INK : "#fff"; c.fill(); c.restore(); }
      let s = "", was = 0; for (const [q, x] of HEARD) if (t - V >= q) { was = s.length; s = x; } const end = t > V + 4.2;
      const q = t > V + 3.3 ? spring(at(t, V + 3.3, 0.5)) : 0; field(c, t, s, { y: 400, h: 190, size: 50, dy: -34 * clamp(q), wet: end ? null : Math.max(0, was - 1), k: out(at(t, 0.15, 0.4)), hint: "…" });
      if (q) pill(c, "قلت «علامة استفهام»، فكتبها  ؟", SW / 2, 548, { size: 30, bg: BLUE, color: "#fff", k: q });
    } };
}, { hush: 1 });

// 3. the name
scene(2.0, YEL, () => {
  S(0, "whoosh", 0.9); S(0.1, "boom", 0.9); S(0.45, "marker", 0.9); S(0.8, "sparkle", 0.7);
  return { from: [540, 1000], draw(c, t, d) { const k = spring(t * 1.2); c.save(); c.translate(SW / 2, 400); c.scale(k, k); c.rotate((1 - k) * -1.2); c.shadowColor = "#0004"; c.shadowBlur = 60; c.shadowOffsetY = 24; rr(c, -165, -165, 330, 330, 76); c.fillStyle = BLUE; c.fill(); c.shadowColor = "transparent"; c.clip(); c.drawImage(shot("icon"), -165, -165, 330, 330); c.restore();
    title(c, t, ["اكتبلي"], { t0: 0.28, y: 760, size: 250, color: INK }); title(c, t, ["[تكلّم، وهو يكتب]"], { t0: 0.6, y: 1030, size: 88, color: INK, mark: BLUE, on: "#fff", step: 0.1 }); } };
});
scene(1.75, BLUE, () => {
  S(0, "whoosh", 0.7); [0.25, 0.5, 0.75].forEach((q, i) => S(q, "thud", 0.9, { n: i }));
  return { draw(c, t) { title(c, t, ["ثلاث مزايا في", "[تطبيق واحد]"], { y: 200, size: 118 });
    [["mic", "ملاحظات صوتية", "#ff7a59"], ["wave", "تفريغ الصوت والفيديو", "#fca311"], ["keyboard", "لوحة مفاتيح كاملة", "#8fe3c8"]].forEach(([ic, s, col], i) => { const k = spring(at(t, 0.22 + i * 0.25, 0.7)); if (t < 0.22 + i * 0.25) return; c.save(); c.translate(SW / 2 + (1 - k) * (i % 2 ? -700 : 700), 620 + i * 235); c.rotate((1 - k) * 0.2 + (i - 1) * 0.008); rr(c, -460, -100, 920, 200, 56); c.fillStyle = "#fff"; c.fill(); rr(c, 290, -72, 144, 144, 44); c.fillStyle = col; c.fill(); icon(c, ic, 362, 0, 46, INK); P(c, s, 250, 0, 68, INK, { align: "right" }); P(c, "١٢٣"[i], -390, 4, 110, "#dfe5f7"); c.restore(); }); } };
});

// 4. notes, 5. files
const chipList = (c, t, L, x, y0, gap, dir) => L.forEach(([q, s, ic], i) => { const k = spring(at(t, q, 0.6)); if (t > q) pill(c, s, x + (1 - k) * 300 * dir, y0 + i * gap, { size: 38, ic, k: Math.max(0.3, k), rot: 0.015 * (i % 2 ? 1 : -1), bg: i % 2 ? "#fff" : YEL }); });
scene(4.3, "#0b6b57", (d) => {
  S(0, "whoosh", 0.8); S(0.1, "thud", 0.6); S(0.3, "recon", 0.6); const L = [[0.5, "الكلام يظهر فورًا", "mic"], [1.0, "أكملها بصوتك لاحقًا", "redo"], [1.9, "اسمع والنص يتابعك", "wave"], [2.35, "نص · Word · PDF", "send"], [3.0, "تصنيف وتثبيت", "pinned"], [3.35, "وبحث في كل شيء", "search"]];
  L.forEach(([q], i) => S(q, "pop", 0.8, { n: i })); S(1.55, "swipe", 0.6); S(2.8, "swipe", 0.6); for (let i = 1; i < 11; i++) S(0.2 + i * 0.115, "tick", 0.25, { n: i });
  return { draw(c, t) { ghosts(c, t, "#0b6b57", "سجّل", 3); const r = "rec" + clamp(Math.floor((t - 0.2) / 0.1), 0, 13), p = "play" + clamp(Math.floor((t - 1.7) / 0.36), 0, 3);
    const [a, b, k] = t < 1.5 ? [r] : t < 2.75 ? ["rec13", p, at(t, 1.5, 0.3)] : [p, "home", at(t, 2.75, 0.3)];
    phone(c, 46, 360, 530, a, { k: out(at(t, 0, 0.5)), rot: -0.02 + 0.012 * Math.sin(live), next: b, nk: k }); title(c, t, ["سجّل [ملاحظاتك بصوتك]"], { y: 180, size: 100 }); P(c, "١", 120, 180, 0.1, "#fff"); chipList(c, t, L, 826, 455, 140, 1); } };
});
scene(4.3, "#fca311", () => {
  S(0, "whoosh", 0.8); S(0.1, "thud", 0.6); const files = [["MP3", "#ff5a4a"], ["MP4", BLUE], ["رسالة صوتية", "#0b6b57"], ["كتاب صوتي", "#7a3ea8"]], F0 = 0.35; files.forEach((_, i) => { S(F0 + i * 0.14, "pop", 0.7, { n: i }); S(F0 + 0.5 + i * 0.12, "suck", 0.7, { n: i }); });
  for (let i = 0; i < 16; i++) S(1.25 + i * 0.1, "tick", 0.3, { n: i }); S(2.95, "ding", 0.9); const L = [[2.5, "مهما كان طويلًا", "recent"], [3.0, "نص وWord وPDF", "send"], [3.25, "ترجمة للفيديو SRT", "text"], [3.5, "شاركه من أي تطبيق", "down"]]; L.forEach(([q], i) => S(q, "pop", 0.7, { n: i + 2 }));
  return { draw(c, t) { const bg = "#fca311"; ghosts(c, t, bg, "نصصوت", 12); const j = "job" + clamp(Math.floor((t - 1.2) / 0.125), 0, 13), bump = pulse(t, 0.9, 0.5) * 0.02;
    c.save(); c.translate(770, 890); c.scale(1 + bump, 1 + bump); c.translate(-770, -890); phone(c, 505, 360, 530, t < 1.2 ? "pick" : j, { k: out(at(t, 0, 0.5)), rot: 0.02 - 0.012 * Math.sin(live) }); c.restore();
    title(c, t, ["فرّغ [أي تسجيل إلى نص]"], { y: 180, size: 100, ...look(bg) });
    files.forEach(([s, col], i) => { const a = spring(at(t, F0 + i * 0.14, 0.5)), g = io(at(t, F0 + 0.5 + i * 0.12, 0.32)); if (t < F0 + i * 0.14 || g >= 1) return; const x = lerp(250, 770, g), y = lerp(500 + i * 190, 760, g) - Math.sin(g * Math.PI) * 120, z = a * (1 - 0.75 * g); c.save(); c.translate(x, y); c.rotate((i % 2 ? 0.05 : -0.05) + g * 1.2); c.scale(z, z); rr(c, -190, -75, 380, 150, 36); c.fillStyle = col; c.fill(); for (let b = 0; b < 9; b++) { const q = 12 + 34 * Math.abs(Math.sin(b * 1.7 + t * 9 + i)); rr(c, 60 + b * 13, -q / 2, 7, q, 4); c.fillStyle = "#ffffffcc"; c.fill(); } P(c, s, -60, 0, 48, "#fff", { max: 220 }); c.restore(); });
    chipList(c, t, L, 252, 500, 170, -1); } };
});

// 6. the keyboard puts itself together
kbScene(1.9, BLUE, "light", () => {
  S(0, "boom", 0.7); S(0.2, "rise", 0.8); const r = rects(layout("ektebli"), slab(5) - BAR); let n = 0; const order = {}; for (const id of r.keys()) order[id] = n++;
  for (let i = 0; i < n; i += 2) S(0.42 + i * 0.013, "snap", 0.4, { n: i }); S(1.2, "thud", 1);
  return { rise: 1, lay: () => ["ektebli", "ektebli", 1], st: (t) => ({ scatter: (id) => { const i = order[id], a = 0.12 + i * 0.013, k = io(at(t, a, 0.5)); return k >= 1 ? null : { x: (1 - k) * (rnd(i) - 0.5) * 1300, y: (1 - k) * (-500 - 900 * rnd(i + 5)), r: (1 - k) * (rnd(i + 9) - 0.5) * 6, z: 1 + (1 - k) * 1.2, a: clamp((t - a + 0.12) * 8), s: 1 - k }; } }),
    draw(c, t) { title(c, t, ["ولوحة مفاتيح", "[فيها كل شيء]"], { y: 170, size: 128 }); } };
}, { hush: 1 });

// 7. what it can do. lay(t) = [from, to, how far]
const go = (t, a, x, y, d = 0.3) => [x, y, io(at(t, a, d))];
kbScene(2.1, YEL, "light", () => {
  const a = "موعدنا غدا الساعة الخامسة، ", q = typing("وس", 0.45, 0.17); S(0.85, "pop", 0.5); S(1.25, "tap", 0.9); S(1.3, "ding", 0.5);
  return { lay: () => ["ektebli", "ektebli", 1], st: (t) => ({ press: q.press(t), bar: t > 0.8 && t < 1.34 ? { items: ["وسط", "وسيلة", "وسوف"], strong: 2, pop: (i) => spring(at(t, 0.8 + i * 0.04, 0.35)), press: { 2: pulse(t, 1.2, 0.2) } } : null }), touch: (t) => [itemX(2, 3), BAR / 2, pulse(t, 1.1, 0.32)],
    draw(c, t) { title(c, t, ["تقترح عليك", "[وتتعلّم كلماتك]"], look(YEL)); field(c, t, a + (t > 1.28 ? "وسوف " : q.text(t))); } };
});
kbScene(2.0, "#f7a8d8", "purple", () => {
  const w = [..."القاهره"].map((x) => (x === "ه" ? "ه" : x)), r = rects(layout("ektebli"), slab(5) - BAR), p = w.map((x) => { const b = r.get(x); return [b.x + b.w / 2, b.y + b.h / 2]; }), A = 0.4, D = 0.85;
  S(A, "glide", 0.9, { d: D }); S(A + D, "ding", 0.5); S(A + D, "pop", 0.8);
  const pt = (k) => { const f = clamp(k) * (p.length - 1), i = Math.min(p.length - 2, Math.floor(f)), u = f - i, g = (j) => p[clamp(j, 0, p.length - 1)], [a, b, d, e] = [g(i - 1), g(i), g(i + 1), g(i + 2)]; return [0, 1].map((n) => 0.5 * (2 * b[n] + (d[n] - a[n]) * u + (2 * a[n] - 5 * b[n] + 4 * d[n] - e[n]) * u * u + (3 * b[n] - a[n] - 3 * d[n] + e[n]) * u ** 3)); };
  return { lay: () => ["ektebli", "ektebli", 1], st: (t) => { const k = io(at(t, A, D)) * 0.6 + at(t, A, D) * 0.4; return { noPop: 1, trail: t > A && t < A + D + 0.05 ? Array.from({ length: 50 }, (_, i) => pt(k * (1 - 0.55 * (1 - i / 49)))) : null, bar: t > A + D ? { items: ["القاهرة"], strong: 0, pop: () => spring(at(t, A + D, 0.4)) } : null }; }, touch: (t) => { const k = io(at(t, A, D)) * 0.6 + at(t, A, D) * 0.4; return [...pt(k), t > A - 0.08 && t < A + D + 0.05 ? 1 : 0]; },
    draw(c, t) { title(c, t, ["مرّر إصبعك", "[وتُكتب الكلمة]"], look("#f7a8d8")); field(c, t, "نلتقي في " + (t > A + D ? "القاهرة " : "")); } };
});
kbScene(3.1, "#0b6b57", "mint", () => {
  const a = typing("3amel", 0.35, 0.11), b = typing("بروجكت", 1.78, 0.085); S(0.95, "pop", 0.5); S(1.2, "tap", 0.9); S(1.25, "ding", 0.5); S(1.48, "switch", 0.6); S(2.34, "pop", 0.5); S(2.55, "tap", 0.9); S(2.6, "ding", 0.6);
  return { lay: (t) => (t < 1.45 ? ["ektebli", "en", io(at(t, 0, 0.3))] : go(t, 1.45, "en", "ektebli", 0.25)), st: (t) => ({ next: t < 1.5 ? "Ar" : "En", press: t < 1.5 ? a.press(t) : b.press(t), bar: t > 0.9 && t < 1.28 ? { items: ["عامل"], strong: 0, big: 1.25, pop: () => spring(at(t, 0.9, 0.35)), press: { 0: pulse(t, 1.14, 0.2) } } : t > 2.3 && t < 2.63 ? { items: ["بروجيكت", "project"], strong: 1, pop: (i) => spring(at(t, 2.3 + i * 0.05, 0.3)), press: { 1: pulse(t, 2.5, 0.2) } } : null }),
    touch: (t) => (t < 1.5 ? [itemX(0, 1), BAR / 2, pulse(t, 1.05, 0.3)] : [itemX(1, 2), BAR / 2, pulse(t, 2.42, 0.3)]),
    draw(c, t) { title(c, t, ["عربي وإنجليزي", "[دون تبديل اللوحة]"], look("#0b6b57")); field(c, t, t < 1.22 ? a.text(t) : t < 1.7 ? "عامل " : t < 2.58 ? "عامل " + b.text(t) : "عامل project "); } };
});
kbScene(3.0, "#fca311", "night", () => {
  const q = typing("150+75+25", 0.42, 0.115), E1 = q.end; S(E1 + 0.05, "ding", 0.9); S(E1 + 0.05, "sparkle", 0.5); S(E1 + 0.75, "tap", 0.9); S(E1 + 0.8, "thud", 0.5);
  return { lay: (t) => ["ektebli", "numpad", io(at(t, 0, 0.32))], zoom: (t) => io(at(t, E1 - 0.05, 0.3)) * (1 - io(at(t, E1 + 0.85, 0.3))), st: (t) => ({ tool: 2, press: q.press(t), noPop: 1, bar: t > E1 + 0.02 && t < E1 + 0.82 ? { items: ["= 250"], strong: 0, big: 1.5, pop: () => spring(at(t, E1 + 0.02, 0.45)), press: { 0: pulse(t, E1 + 0.7, 0.2) } } : null }), touch: (t) => [itemX(0, 1), BAR / 2, pulse(t, E1 + 0.6, 0.3)],
    draw(c, t) { title(c, t, ["اكتب المسألة", "[والناتج جاهز]"], look("#fca311")); field(c, t, "المجموع " + (t > E1 + 0.78 ? "250" : q.text(t)), { size: 62 }); } };
});
kbScene(3.9, "#b3245a", "rose", () => {
  const full = "الاجتماع غدًا الساعة العاشرة صباحًا", cuts = [full.length, 27, 19, 12], A = 0.45, kAt = (t) => io(at(t, A, 0.85)), dx = (t) => kAt(t) * (16 + 26 * 2.5) * DP * 1.0; const R = 1.65, U = 2.62;
  [1, 2, 3].forEach((i) => S(A + [0, 0.3, 0.45, 0.62][i], "ratchet", 0.9, { n: i })); S(R, "suck", 1); S(R + 0.12, "pop", 0.5); S(U, "tap", 0.9); S(U + 0.06, "unsuck", 1); S(U + 0.1, "ding", 0.6);
  const sx = (id) => { const b = rects(layout("ektebli"), slab(5) - BAR).get(id); return [b.x + b.w / 2, b.y + b.h / 2]; }, [X, Y] = sx("DELETE");
  return { lay: () => ["ektebli", "ektebli", 1], st: (t) => ({ slider: t > A - 0.05 && t < R + 0.08 ? { dx: dx(t), a: 1 - at(t, R, 0.08) } : null, bar: t > R + 0.05 && t < U + 0.05 ? { items: ["↶ الساعة العاشرة صباحًا"], big: 1.1, pop: () => spring(at(t, R + 0.05, 0.4)), press: { 0: pulse(t, U - 0.05, 0.2) } } : null }),
    touch: (t) => (t < R + 0.1 ? [X - dx(t), Y, at(t, A - 0.15, 0.1) * (1 - at(t, R, 0.1))] : [itemX(0, 1), BAR / 2, pulse(t, U - 0.14, 0.32)]),
    draw(c, t) { title(c, t, ["اسحب من زر الحذف", "[لتحذف كلمات]"], { ...look("#b3245a"), t1: R + 0.1 }); title(c, t, ["حذفت بالخطأ؟", "[أعدها بلمسة]"], { ...look("#b3245a"), t0: R + 0.28 });
      const n = dx(t) < 16 * DP ? 0 : Math.min(3, 1 + Math.floor((dx(t) / DP - 16) / 26)); const s = t > R && t < U + 0.04 ? "الاجتماع غدًا " : full; field(c, t, s, { sel: t < R && n ? full.split(" ").slice(0, 5 - n).join(" ").length + 1 : null }); } };
});
kbScene(3.1, "#f0c08a", "coffee", () => {
  const A = 0.4, D = 0.9, s = "اكتب من هنا إلى هناك", kk = (t) => Math.sin(at(t, A, D) * Math.PI), cur = (t) => s.length - Math.round(kk(t) * 15); let last = -1; for (let i = 0; i < 60; i++) { const q = cur(A + (D * i) / 60); if (q !== last && i) S(A + (D * i) / 60, "tick", 0.5, { n: q }); last = q; }
  const F = [1.75, 2.35]; F.forEach((q) => S(q, "flick", 0.9)); const b = rects(layout("ektebli"), slab(5) - BAR).get("SPACE"), X = b.x + b.w / 2, Y = b.y + b.h / 2;
  return { lay: (t) => (t < F[1] ? go(t, F[0] + 0.06, "ektebli", "en") : go(t, F[1] + 0.06, "en", "ektebli")), st: (t) => ({ next: t > F[0] + 0.1 && t < F[1] + 0.1 ? "Ar" : "En", press: { SPACE: t > A - 0.05 && t < A + D ? 0.7 : Math.max(pulse(t, F[0] - 0.05, 0.22), pulse(t, F[1] - 0.05, 0.22)) } }),
    touch: (t) => (t < 1.5 ? [X + kk(t) * 190, Y, t > A - 0.1 && t < A + D + 0.05 ? 1 : 0] : [X + 170 * (io(at(t, F[t < 2.1 ? 0 : 1] - 0.04, 0.16)) * 2 - 1), Y, pulse(t, F[t < 2.1 ? 0 : 1] - 0.1, 0.3)]),
    draw(c, t) { const l = look("#f0c08a"); title(c, t, ["زر المسافة", "[يحرّك المؤشر]"], { ...l, t1: 1.45 }); title(c, t, ["وبسحبة سريعة", "[تتغيّر اللغة]"], { ...l, t0: 1.62 }); const k = at(t, F[0] + 0.1, 0.3); if (t < F[0] + 0.25) { c.save(); c.globalAlpha = 1 - at(t, F[0] + 0.05, 0.15); field(c, t < 1.5 && t > A ? 0 : t, s, { cursor: cur(t) }); c.restore(); }
      if (k > 0) ["العربية", "English", "Español", "Italiano", "Português"].forEach((n, i) => pill(c, n, [962, 768, 561, 348, 130][i], 447, { size: 34, k: spring(at(t, F[0] + 0.1 + i * 0.06, 0.45)), bg: (t < F[1] + 0.06 ? i === 1 : i === 0) ? YEL : "#fff" })); } };
});
const LN = [["ektebli", "ترتيب اكتبلي"], ["windows", "ويندوز"], ["android", "سامسونج وجوجل"], ["iphone", "آيفون"], ["asus", "هاتف كلاسيكي"], ["wide", "مفاتيح أعرض"], ["azerty", "أزيرتي"], ["phonetic", "حسب النطق الإنجليزي"], ["alphabet", "أ ب ت ث"], ["tablet", "شاشة كبيرة"], ["invented", "المبتكَر"], ["keypad", "١٢ مفتاحًا"]];
const stepName = (c, s, i, n, t, a, y = 440, col = "#fff", ink = INK) => { const k = spring(at(t, a, 0.3) + 0.12); c.save(); c.translate(SW / 2, y); rr(c, -420, -72, 840, 144, 72); c.fillStyle = col; c.fill(); c.save(); rr(c, -420, -72, 840, 144, 72); c.clip(); P(c, s, 40, (1 - k) * 90, 66, ink, { max: 600 }); c.restore(); P(c, [...String(i + 1)].map((x) => east[(+x + 9) % 10]).join(""), -350, 0, 60, "#9aa6cc"); c.restore(); };
kbScene(4.5, BLUE, "light", () => {
  const A = 0.42, D = 0.32; LN.forEach((_, i) => i && S(A + i * D - 0.16, "shuffle", 0.8, { n: i })); S(4.05, "thud", 0.6);
  return { lay: (t) => { const i = clamp(Math.floor((t - A) / D + 0.5), 0, 11); return i ? go(t, A + (i - 0.5) * D, LN[i - 1][0], LN[i][0], 0.24) : ["ektebli", "ektebli", 1]; }, st: () => ({ noPop: 1 }),
    draw(c, t) { title(c, t, ["الترتيب الذي تعرفه", "[من ١٢ ترتيبًا عربيًا]"], look(BLUE)); const i = clamp(Math.floor((t - A) / D + 0.5), 0, 11); stepName(c, LN[i][1], i, 12, t, i ? A + (i - 0.5) * D : 0.1); } };
});
const TH = [["classic", "كلاسيكي", "#8b93a5"], ["light", "فاتح", BLUE], ["dark", "داكن", "#8fa4ff"], ["black", "أسود", "#ffe04a"], ["forest", "أخضر داكن", "#ffc857"], ["night", "ليلي", "#fca311"], ["purple", "بنفسجي", "#f7a8d8"], ["coffee", "قهوة", "#f0c08a"], ["rose", "وردي", "#b3245a"], ["sand", "رملي", "#8a4b14"], ["mint", "نعناعي", "#0b6b57"], ["blend", "ألوان متدرجة", "#1f2a7a"]];
{ const A = 0.4, D = 0.3, step = (t) => clamp(Math.floor((t - A) / D + 1), 0, 11), at0 = (i) => A + (i - 1) * D;
  kbScene(4.3, TH[0][2], "classic", () => { TH.forEach((_, i) => i && S(at0(i), "shutter", 0.8, { n: i })); S(at0(11), "sparkle", 0.8);
    return { lay: () => ["keypad", "ektebli", 1], skinAt: (t) => { const i = step(t); return i ? mixSkin(SKINS[TH[i - 1][0]], SKINS[TH[i][0]], at(t, at0(i), 0.12)) : SKINS.classic; }, bump: (t) => { const i = step(t); return i ? 0.03 * (1 - out(at(t, at0(i), 0.22))) : 0; }, layIn: 1,
      under(c, t) { const i = step(t); if (i) { c.fillStyle = TH[i - 1][2]; c.fillRect(0, 0, SW, SH); wipe(c, TH[i][2], SW / 2, 900, out(at(t, at0(i), 0.28))); } },
      draw(c, t) { const i = step(t), bg = TH[i][2]; title(c, t, ["غيّر شكلها", "[كما تحب]"], { ...look(bg), t1: 3.72 }); title(c, t, ["أو اختر ألوانك", "[أو صورة من عندك]"], { ...look(bg), t0: 3.8, step: 0.03 }); stepName(c, TH[i][1], i, 12, t, i ? at0(i) : 0.1); } }; }); }
kbScene(2.9, "#ffc857", "forest", () => {
  const rows = [{ t: "رمز التحقق من البنك: 482913، لا تشاركه", code: "482913" }, { t: "العنوان: شارع النيل، الدور الثالث", pin: 1 }, { t: "شكرًا جزيلًا، وصلت الرسالة" }]; S(0.08, "tap", 0.6); rows.forEach((_, i) => S(0.35 + i * 0.1, "slide", 0.6, { n: i })); S(0.75, "pop", 0.8); S(1.5, "tap", 0.9); S(1.55, "ding", 0.6);
  return { lay: (t) => ["ektebli", "clips", io(at(t, 0.1, 0.25))], st: (t) => ({ tool: 4, panel: { clips: { rows, pop: (i) => out(at(t, 0.3 + i * 0.1, 0.35)), code: spring(at(t, 0.72, 0.4)), codePress: pulse(t, 1.44, 0.25) } } }), touch: (t) => (t < 0.6 ? [toolX(4), BAR / 2, pulse(t, 0, 0.3)] : [16 + 55 * DP, BAR + 48 * DP + 8 + 17 * DP, pulse(t, 1.35, 0.35)]),
    draw(c, t) { const l = look("#ffc857"); title(c, t, ["آخر ٥٠ نصًا نسخته", "[ثبّت وابحث والصق]"], { ...l, t1: 1.62 }); title(c, t, ["ويلتقط لك", "[الرمز وحده]"], { ...l, t0: 1.75 }); field(c, t, t > 1.52 ? "482913" : "", { size: 64, hint: "رمز التحقق" }); } };
});
kbScene(2.4, "#8fa4ff", "dark", () => {
  const q = typing("قطة", 0.5, 0.15), found = ["😺", "😸", "😹", "😻", "😼"]; found.forEach((_, i) => S(0.98 + i * 0.05, "pop", 0.55, { n: i })); S(1.55, "tap", 0.9); S(1.58, "sparkle", 0.5);
  return { lay: (t) => ["clips", "ektebli", io(at(t, 0, 0.28))], st: (t) => ({ press: q.press(t), noPop: 1, bar: { query: q.text(t), found: t > 0.95 ? found : [], pop: (i) => spring(at(t, 0.95 + i * 0.05, 0.4)) } }), touch: (t) => [(172 + 3 * 40) * DP, BAR / 2, pulse(t, 1.42, 0.3)],
    draw(c, t) { title(c, t, ["ابحث عن الإيموجي", "[بالعربية]"], look("#8fa4ff")); field(c, t, "اشتقت إليك يا لولو ", { cursor: t < 1.55 }); const k = spring(at(t, 1.55, 0.5)); if (t > 1.55) { c.save(); const g = inn(at(t, 2.15, 0.25)); mid(c, "😻", 530, 447 - 4, 84 * k * (1 + 0.15 * Math.sin(t * 20) * (1 - at(t, 1.6, 0.5))), "#000", { font: "Emo" }); c.restore(); } } };
});
kbScene(2.7, "#8a4b14", "sand", () => {
  const full = "نلتقي يوم السبت في المكتبة", seq = [[0.5, "SELECT"], [0.72, "WL"], [0.9, "WL"], [1.08, "WL"], [1.4, "CUT"], [1.85, "UNDO"]]; seq.forEach(([q, n]) => S(q, n === "CUT" ? "suck" : n === "UNDO" ? "unsuck" : "key", 0.9)); const w = full.split(" ");
  return { lay: (t) => ["ektebli", "control", io(at(t, 0.05, 0.3))], st: (t) => ({ tool: 3, noPop: 1, press: Object.fromEntries(seq.map(([q, n]) => [n, pulse(t, q - 0.04, 0.2)]).filter((x) => x[1])) }),
    draw(c, t) { const l = look("#8a4b14"); title(c, t, ["حرّك وحدّد وقصّ والصق", "[بدقة وبلمسة]"], l); const n = seq.slice(1, 4).filter(([q]) => t > q).length, cut = t > 1.42 && t < 1.88; field(c, t, cut ? "نلتقي يوم " : full, { sel: n && !cut && t < 1.88 ? w.slice(0, 5 - n).join(" ").length + 1 : null }); const k = spring(at(t, 1.87, 0.4)); if (t > 1.87) pill(c, "تراجع", 170, 447, { size: 36, ic: "undo", bg: YEL, k }); } };
});
kbScene(2.5, BLUE, "classic", () => {
  const A = 0.85; S(A - 0.05, "tap", 0.9); for (let i = 0; i < 9; i++) S(A + 0.12 + i * 0.05, "chime", 0.35, { n: i }); const a = "العلم نور والجهل ظلام", b = "الْعِلْمُ نُورٌ وَالْجَهْلُ ظَلَام".split(" ");
  return { lay: (t) => ["control", "tools", io(at(t, 0.05, 0.3))], st: (t) => ({ panel: { tools: { press: { 1: pulse(t, A - 0.08, 0.25) }, note: t > A + 0.5 ? "تم. التراجع في الشريط بالأعلى" : undefined } }, bar: t > A + 0.55 ? { items: ["↶ تراجع"], pop: () => spring(at(t, A + 0.55, 0.4)) } : null }), touch: (t) => [W * 0.75, BAR + 28 * DP + 62, pulse(t, A - 0.18, 0.34)],
    draw(c, t) { title(c, t, ["أضف التشكيل", "[بضغطة واحدة]"], look(BLUE)); const n = clamp(Math.floor((t - A - 0.1) / 0.11), 0, 4); field(c, t, a.split(" ").map((x, i) => (i < n ? b[i] : x)).join(" "), { size: 70, h: 170, cursor: false }); } };
});
kbScene(3.1, "#ff7a59", "light", () => {
  const rows = ["أنا في الطريق، الساعة الآن {ساعة}", "تم التحويل، شكرًا لك", "نلتقي يوم {يوم} إن شاء الله"], q = typing("التاريخ", 1.72, 0.075); rows.forEach((_, i) => S(0.2 + i * 0.07, "slide", 0.5, { n: i })); S(0.95, "tap", 0.9); S(1.0, "ding", 0.5); S(1.6, "switch", 0.5); S(2.3, "pop", 0.7); S(2.35, "pop", 0.7); S(2.62, "tap", 0.9); S(2.66, "ding", 0.6);
  return { lay: (t) => (t < 1.5 ? ["tools", "phrases", io(at(t, 0.05, 0.25))] : go(t, 1.5, "phrases", "ektebli", 0.2)), st: (t) => ({ press: q.press(t), noPop: 1, panel: { phrases: { rows, pop: (i) => out(at(t, 0.15 + i * 0.07, 0.35)), press: { 0: pulse(t, 0.9, 0.25) } } }, bar: t > 2.28 && t < 2.7 ? { items: ["1 يناير 2027", "23 رجب 1448 هـ"], strong: 1, pop: (i) => spring(at(t, 2.28 + i * 0.05, 0.35)), press: { 1: pulse(t, 2.57, 0.2) } } : null }),
    touch: (t) => (t < 1.5 ? [W * 0.7, BAR + 42 * DP + 21 * DP, pulse(t, 0.8, 0.34)] : [itemX(1, 2), BAR / 2, pulse(t, 2.48, 0.3)]),
    draw(c, t) { const l = { color: INK, mark: INK, on: YEL }; title(c, t, ["رسائلك الجاهزة", "[بالوقت والتاريخ]"], { ...l, t1: 1.45 }); title(c, t, ["اكتب «التاريخ»", "[ميلادي أو هجري]"], { ...l, t0: 1.58 }); field(c, t, t < 0.97 ? "" : t < 1.55 ? "أنا في الطريق، الساعة الآن 8:30 م" : t < 2.64 ? q.text(t) : "23 رجب 1448 هـ "); } };
});
kbScene(4.2, YEL, "dark", () => {
  const T = [0.1, 1.0, 1.95, 2.7, 3.4], N = ["بيد واحدة", "عائمة في أي مكان", "١٢ مفتاحًا", "بمفاتيح الكمبيوتر", "بالحجم الذي تريده"]; T.forEach((q, i) => S(q, i ? "switch" : "thud", 0.8, { n: i })); S(1.25, "whoosh", 0.4); S(1.6, "whoosh", 0.3); [3.45, 3.62, 3.79].forEach((q, i) => S(q, "stretch", 0.7, { n: i }));
  const fl = (t) => io(at(t, T[1], 0.3)) * (1 - io(at(t, T[2], 0.28)));
  return { lay: (t) => (t < T[2] ? ["ektebli", "ektebli", 1] : t < T[3] ? go(t, T[2], "ektebli", "keypad") : t < T[4] ? go(t, T[3], "keypad", "computer") : go(t, T[4], "computer", "ektebli", 0.25)),
    hAt: (t) => { const r = io(at(t, T[3], 0.3)) * (1 - io(at(t, T[4], 0.25))); let h = slab(5) + ROW * 0.45 * r; for (const [i, q] of [3.62, 3.79].entries()) h += (i ? 60 : -150) * spring(at(t, q, 0.4)); return h; },
    st: (t) => ({ noPop: 1, hand: spring(at(t, T[0], 0.5)) * (1 - io(at(t, T[1] - 0.1, 0.2))), handle: fl(t) }), move: (t) => { const f = fl(t); return { z: 1 - 0.24 * f, x: Math.sin((t - T[1]) * 5.5) * 130 * f, y: f * (Math.cos((t - T[1]) * 5.2) * 90 - 20) }; },
    draw(c, t) { const l = look(YEL); title(c, t, ["على [الشكل الذي يناسبك]"], { ...l, y: 150 }); const i = T.filter((q) => t >= q).length - 1; if (i >= 0) { const k = spring(at(t, T[i], 0.45)); pill(c, N[i], SW / 2, 330, { size: 66, bg: BLUE, color: "#fff", k: 0.5 + 0.5 * k }); } } };
});

// 8. and the rest
const GAP = LONG ? 0.5 : 0.16;
scene(LONG ? 6.4 : 3.3, "#0e1320", () => {
  const L = [["settings", "كلمات السر من مدير كلمات المرور"], ["text", "مدقق إملائي لهاتفك كله"], ["mic", "أوامر صوتية: سطر جديد، احذف هذا"], ["phrases", "اختصارات تتحول إلى نص كامل"], ["123", "صف أرقام، عربية أو إنجليزية"], ["tools", "شريط أدوات ترتّبه بنفسك"], ["globe", "خمس لغات"], ["resize", "يتعلّم موضع إصبعك"], ["close", "إخفاء أي اقتراح لا يعجبك"], ["clipboard", "نسخة احتياطية لكل شيء"]];
  S(0, "whoosh", 0.7); L.forEach((_, i) => S(0.3 + i * GAP, "snap", 0.9, { n: i * 2 })); S(0.5 + 10 * GAP, "boom", 0.5);
  return { draw(c, t, d) { title(c, t, ["وأيضًا…"], { y: 130, size: 120 }); L.forEach(([ic, s], i) => { const a = 0.28 + i * GAP, k = spring(at(t, a, 0.5)); if (t < a) return; const y = 275 + i * 104, hot = 1 - at(t, a + 0.1, 0.5); c.save(); c.translate(SW / 2 + (1 - k) * (i % 2 ? -500 : 500), y); rr(c, -490, -44, 980, 90, 30); c.fillStyle = css(blend(hex("#1c2437"), hex(YEL), hot)); c.fill(); const col = hot > 0.5 ? INK : "#fff"; icon(c, ic, 430, 0, 26, hot > 0.5 ? INK : YEL); P(c, s, 380, 0, 46, col, { align: "right", max: 840 }); c.restore(); }); } };
});
// 9. private
scene(2.7, "#0b6b57", () => {
  S(0, "whoosh", 0.8); S(0.15, "lock", 1); S(0.2, "boom", 0.6); ["a", "b", "c", "d"].forEach((_, i) => S(0.95 + i * 0.22, "strike", 0.6, { n: i }));
  return { draw(c, t) { ghosts(c, t, "#0b6b57", "خاصّ", 21); title(c, t, ["لا يملك حتى", "[إذن الإنترنت]"], { y: 300, size: 138 }); ["لا حساب", "لا إعلانات", "لا تتبّع", "لا يتذكر كلمات السر"].forEach((s, i) => { const a = 0.9 + i * 0.22, k = spring(at(t, a, 0.5)); if (t > a) { c.save(); c.translate(SW / 2, 730 + i * 135); c.scale(k, k); const w = width(c, s, 78); P(c, s, 40, 0, 78, "#fff"); icon(c, "close", w / 2 + 100, 0, 44, YEL); c.restore(); } }); } };
});
// 10. open
scene(3.3, "#0e1320", () => {
  S(0, "whoosh", 0.8); S(0.1, "boom", 0.7); for (let i = 0; i < 34; i++) S(0.55 + i * 0.03, "key", 0.35, { n: i }); S(1.65, "ding", 0.8); S(1.9, "marker", 0.6);
  const code = ["Sums.of(before)", "Live::new(&models)", "Erase.keep(text, words)", "Glide.decode(xs, ys, map)", "add_marks(text)", "Picks.of(copied)", "Dates.hijri(now)", "Tidy.plain(text)", "Layouts.letters(options)", "onSwipeLanguage(forward)", "Spoken.hear(commit)", "Skin(theme)"];
  return { draw(c, t) { c.save(); c.globalAlpha = 0.16; code.forEach((s, i) => mid(c, s, (rnd(i + 3) * 0.9 + 0.05) * SW, ((i * 130 - live * 70 + 2000) % 1560) - 60, 44, "#8fa4ff", { font: "Consolas", dir: "ltr" })); c.restore();
    title(c, t, ["مفتوح المصدر", "[بالكامل]"], { y: 360, size: 158 }); const k = out(at(t, 0.35, 0.4)), u = "github.com/AhmadMansy/ektebli", n = clamp(Math.floor((t - 0.55) / 0.034), 0, u.length); c.save(); c.globalAlpha = k; c.translate(SW / 2, 830); c.scale(0.9 + 0.1 * k, 0.9 + 0.1 * k); rr(c, -490, -75, 980, 150, 40); c.fillStyle = "#1c2437"; c.fill(); mid(c, "›", -440, 0, 60, YEL, { font: "Consolas" }); const w = mid(c, u.slice(0, n), -400, 0, 51, "#fff", { font: "Consolas", align: "left", dir: "ltr" }); if ((live * 2) % 1 < 0.6) { c.fillStyle = YEL; c.fillRect(-392 + w, -32, 24, 62); } c.restore();
    title(c, t, ["اقرأ الشيفرة، وعدّلها، وشارك"], { y: 1030, size: 64, t0: 1.7 }); const q = spring(at(t, 1.95, 0.5)); if (t > 1.95) pill(c, "رخصة Apache 2.0", SW / 2, 1170, { size: 44, bg: YEL, k: q }); } };
});
// 11. the end
scene(3.4, BLUE, () => {
  S(0, "whoosh", 1); S(0.12, "boom", 1); S(0.55, "marker", 0.8); S(1.0, "pop", 1); S(1.25, "pop", 0.8); S(1.3, "sparkle", 0.9);
  const r = rects(layout("ektebli"), slab(5) - BAR), L = [...r.values()].filter((b) => !b.k.act);
  return { draw(c, t) { L.forEach((b, i) => { const k = (live * 0.16 + rnd(i) * 1.2) % 1.2; c.save(); c.translate(rnd(i + 11) * SW, SH + 100 - k * 1700); c.rotate((rnd(i + 5) - 0.5) * 1.6 + live * 0.2); c.globalAlpha = 0.14; rr(c, -56, -62, 112, 124, 24); c.fillStyle = "#fff"; c.fill(); P(c, b.k.l, 0, 0, 62, BLUE, { font: "KB", weight: 400 }); c.restore(); });
    const k = spring(t * 1.1); c.save(); c.translate(SW / 2, 330); c.scale(k, k); c.shadowColor = "#0006"; c.shadowBlur = 60; c.shadowOffsetY = 24; rr(c, -145, -145, 290, 290, 66); c.fillStyle = "#fff"; c.fill(); c.shadowColor = "transparent"; rr(c, -137, -137, 274, 274, 60); c.clip(); c.drawImage(shot("icon"), -137, -137, 274, 274); c.restore();
    title(c, t, ["[اكتبلي]"], { y: 650, size: 210, t0: 0.3 }); title(c, t, ["تكلّم، وهو يكتب"], { y: 893, size: 80, t0: 0.65 });
    const q = spring(at(t, 1.0, 0.5)); if (t > 1) { const z = q * (1 + 0.025 * Math.sin(live * 5)); pill(c, "مجانًا على Google Play", SW / 2, 1050, { size: 60, k: z, pad: 0.9 }); } if (t > 1.25) { c.save(); c.globalAlpha = at(t, 1.25, 0.3); P(c, "مفتوح المصدر  ·  بلا إعلانات  ·  بلا إنترنت", SW / 2, 1182, 42, "#dfe5ff"); P(c, "sanabelapps.com", SW / 2, 1262, 44, YEL); c.restore(); } } };
});
// 12. who made it
scene(2.3, "#fffaf0", () => {
  S(0, "whoosh", 0.8); S(0.16, "thud", 0.9); S(0.35, "sparkle", 0.8);
  return { from: [SW / 2, 640], draw(c, t) { const k = spring(at(t, 0.08, 0.7)), z = (0.5 + 0.5 * k) * (1 + live * 0.008), im = shot("maker"), w = 800, h = (w * im.height) / im.width; c.save(); c.globalAlpha = at(t, 0.06, 0.15); c.translate(SW / 2, 620 + (1 - k) * 120); c.scale(z, z); c.imageSmoothingQuality = "high"; c.drawImage(im, -w / 2, -h / 2, w, h); c.restore();
    const q = out(at(t, 0.5, 0.45)); c.save(); c.globalAlpha = q; P(c, "sanabelapps.com", SW / 2, 930 + (1 - q) * 40, 58, INK); c.restore(); } };
});

// ---- time. Each scene plays at `v`; a line starts at its second of the scene, and the scene does not pass |second| before the
// narrator gets there, nor `stop` before the line is over; there it stays `rest` more, to be read.
const SAY = [
  { v: 1, say: [["00", 0.02, "لا تكتب |1.2| تكلم", 1.24]] }, { v: 0.9, over: 1 },
  { v: 1, say: [["02a", 0.2, "", 0.82], ["02b", 5.22, "", 6.4]] },
  { say: [["03", 0.25, "اكتبلي |0.58| تكلم، وهو يكتب", 1.9]] },
  { say: [["04", 0.1, "ثلاث مزايا في تطبيق واحد: |0.22| ملاحظات صوتية، |0.47| وتفريغ الصوت والفيديو، |0.72| ولوحة مفاتيح كاملة.", 1.65]] },
  { say: [["05", 0.1, "سجل ملاحظاتك بصوتك، |0.48| فيظهر الكلام فورا، |0.98| وأكملها لاحقا. |1.5| اسمع التسجيل والنص يتابعك، |2.33| واحفظه نصا أو وورد أو بي دي إف، |2.98| ثم صنف |3.33| وابحث في كل شيء.", 4.2]] },
  { say: [["06", 0.1, "فرغ أي تسجيل إلى نص: صوتا، أو فيديو، أو رسالة، أو كتابا كاملا، |0.84| مهما كان |2.48| طويلا. |2.98| واحفظه نصا أو ملفا |3.23| أو ترجمة للفيديو، |3.48| وشاركه من أي تطبيق.", 4.2]] },
  { v: 0.85, say: [["07", 0.15, "", 1.8]] },
  { say: [["08", 0.1, "تقترح عليك الكلمات، |1.1| وتتعلم كلماتك.", 2]] },
  { say: [["09", 0.1, "مرر إصبعك |0.38| على الحروف، فتكتب الكلمة.", 1.9]] },
  { say: [["10", 0.1, "اكتب العربية بحروف إنجليزية، |1.06| أو الإنجليزية بحروف عربية، |2.44| دون تبديل اللوحة.", 3]] },
  { say: [["11", 0.1, "اكتب المسألة وسط كلامك، فيظهر الناتج، |2.02| وتضيفه بلمسة.", 2.9]] },
  { say: [["12", 0.1, "اسحب من زر الحذف لتحديد الكلمات، |1.56| وارفع إصبعك لتحذفها. حذفت بالخطأ؟ |2.46| أعدها بلمسة.", 3.8]] },
  { say: [["13", 0.1, "زر المسافة يحرك المؤشر، |1.45| وبسحبة سريعة تتغير اللغة، |2.22| بين خمس لغات.", 3]] },
  { v: 0.7, say: [["14", 0.05, "", 4.4]] },
  { v: 0.85, rest: 1.1, say: [["15", 0.05, "وغير شكلها كما تحب: اثنا عشر شكلا جاهزا، |3.72| أو ألوانك، أو صورة من عندك.", 4.25]] },
  { say: [["16", 0.1, "تحفظ آخر خمسين نصا نسختها، |1.3| وتلتقط لك رمز التحقق وحده.", 2.8]] },
  { v: 0.85, say: [["17", 0.1, "", 2.35]] },
  { v: 0.8, say: [["18", 0.1, "حدد، |1.3| وقص، والصق بدقة، |1.78| وتراجع بلمسة.", 2.6]] },
  { v: 0.85, say: [["19", 0.1, "", 2.45]] },
  { v: 0.95, rest: 0.35, say: [["20", 0.1, "رسائلك جاهزة بالوقت والتاريخ، |1.42| ميلاديا أو هجريا. |2.5|", 3]] },
  { say: [["21", 0.05, "وعلى الشكل الذي يناسبك: بيد واحدة، |0.88| أو عائمة، |1.93| أو باثني عشر زرا، |2.68| أو بمفاتيح الكمبيوتر، |3.38| وبالحجم الذي تريده.", 4.1]] },
  { v: 0.95, say: [["22", 0.05, "وأيضا: كلمات السر، |0.77| ومدقق إملائي، |1.27| وأوامر صوتية، |1.77| واختصارات، |2.77| وشريط ترتبه بنفسك، |4.77| ونسخة احتياطية لكل شيء.", 6.3]] },
  { say: [["23", 0.1, "لا يملك حتى إذن الإنترنت. |0.88| لا حساب، |1.1| ولا إعلانات، |1.32| ولا تتبع، |1.54| ولا يتذكر كلمات السر.", 2.6]] },
  { say: [["24", 0.1, "وهو مفتوح المصدر بالكامل. |1.66| اقرأ الشيفرة، وعدلها، وشارك.", 3.2]] },
  { say: [["25", 0.25, "اكتبلي. |0.95| حمله مجانا من جوجل بلاي.", 2.8]] },
  { say: [["26", 0.3, "", 2.2]] },
];
let LENGTH = 0;
SCENES.forEach((sc, i) => {
  const { v = 0.95, say = [], rest = 0 } = LONG ? SAY[i] : { v: 1 }, pts = [[0, 0]]; let u = 0, s = 0;
  const play = (to) => { if (to > s) { u += (to - s) / v; pts.push([u, (s = to)]); } }, wait = (until) => { if (until > u) pts.push([(u = until), s]); };
  sc.s = LENGTH;
  for (const [id, from, text, stop] of say) {
    const line = LINES[id], all = text.replace(/\|[\d.]+\|/g, "").length; let said = 0; play(from); const u0 = u; SOUNDS.push({ out: LENGTH + u0, name: "SAY", gain: 1, at: line.at, d: line.d });
    text.split("|").forEach((x, j) => { if (j % 2 === 0) { said += x.length; return; } const q = (said / all) * line.d, near = [...line.pauses, line.d].sort((a, b) => Math.abs(a - q) - Math.abs(b - q))[0]; play(+x); wait(u0 + (Math.abs(near - q) < 0.7 ? near : q) - 0.05); });
    play(stop); wait(Math.max(u0 + line.d + 0.02, u + rest));
  }
  play(sc.d); sc.D = u; LENGTH += u;
  sc.time = (x) => { let j = 1; while (j < pts.length - 1 && pts[j][0] < x) j++; const [a, b] = [pts[j - 1], pts[j]]; return x > b[0] ? b[1] + (x - b[0]) * v : lerp(a[1], b[1], (x - a[0]) / (b[0] - a[0] || 1)); };
  sc.when = (x) => { let j = 1; while (j < pts.length - 1 && pts[j][1] < x) j++; const [a, b] = [pts[j - 1], pts[j]]; return b[1] === a[1] ? a[0] : lerp(a[0], b[0], (x - a[1]) / (b[1] - a[1])); };
});
for (const q of SOUNDS) { const sc = SCENES[q.scene]; if (sc) { if (q.d) q.d = sc.when(q.t + q.d) - sc.when(q.t); q.t = sc.s + sc.when(q.t); } else q.t = q.out; q.t = +q.t.toFixed(4); }
SOUNDS.sort((a, b) => a.t - b.t);

// ---- one frame
function wipe(c, color, x, y, k) { if (k <= 0) return; c.fillStyle = color; if (k >= 1) return c.fillRect(0, 0, SW, SH); c.beginPath(); c.arc(x, y, 1500 * k, 0, 7); c.fill(); }
function frame(c, T) {
  T = clamp(T, 0, LENGTH - 1e-4); const i = SCENES.findIndex((s) => T < s.s + s.D), sc = SCENES[i], t = sc.time(T - sc.s), prev = SCENES[i - 1];
  c.setTransform(1, 0, 0, 1, 0, 0); c.globalAlpha = 1; c.fillStyle = prev ? (prev.lastBg ?? prev.bg) : sc.bg; c.fillRect(0, 0, SW, SH);
  if (prev && !prev.kb && !sc.kb && t < 0.24) { c.save(); live = prev.D + T - sc.s; prev.draw(c, prev.d + t, prev.d); c.restore(); }
  live = T - sc.s;
  wipe(c, sc.bg, ...(sc.from ?? [SW / 2, sc.kb ? 930 : SH * 0.6]), out(at(t, 0, 0.42)));
  if (!prev?.kb || !sc.kb) { if (t < 0.24 && prev && !(prev.kb && sc.kb)) { c.save(); c.beginPath(); c.arc(...(sc.from ?? [SW / 2, SH * 0.6]), 1500 * out(at(t, 0, 0.42)), 0, 7); c.clip(); paint(c, sc, t, prev); c.restore(); return; } }
  paint(c, sc, t, prev);
}
function paint(c, sc, t, prev) {
  sc.under?.(c, t);
  if (sc.kb) {
    const pk = prev?.kb ? prev : null, [a, b, k] = sc.lay(t), m = sc.move?.(t) ?? { z: 1, x: 0, y: 0 };
    let la = a, lb = b, lk = k; if (sc.layIn && t < 0.3) { la = "keypad"; lk = io(at(t, 0, 0.3)); } else if (pk && t < 0.28 && k >= 1) { const e = pk.lay(pk.d)[1]; if (e !== b) { la = e; lk = io(at(t, 0, 0.28)); } }
    const skin = sc.skinAt?.(t) ?? (pk ? mixSkin(pk.skinAt?.(pk.d) ?? SKINS[pk.skin], SKINS[sc.skin], at(t, 0.02, 0.26)) : SKINS[sc.skin]);
    const ky = sc.ky ?? KY, up = sc.rise ? (1 - spring(at(t, 0.05, 0.6))) * 900 : pk?.ky ? lerp(pk.ky - ky, 0, io(t / 0.3)) : 0, hit = sc.rise ? 0 : 0.035 * Math.sin(Math.PI * at(t, 0, 0.3)) - (sc.bump?.(t) ?? 0);
    const z = sc.zoom?.(t) ?? 0; c.save(); if (z) { c.translate(SW / 2, 520 * z); c.scale(1 + 0.06 * z, 1 + 0.06 * z); c.translate(-SW / 2, -520 * z); }
    sc.draw(c, t, sc.d); const h = sc.hAt?.(t) ?? slab(5), zz = (1 - hit) * m.z;
    c.translate(KX + W / 2 + m.x, ky + up + m.y + h / 2 + (slab(5) - h) * 0.5); c.scale(zz, zz); c.translate(-W / 2, -h / 2); const st = { ...sc.st?.(t) }; if (pk && t < 0.3) st.panel = { ...pk.st?.(pk.d).panel, ...st.panel }; drawKeyboard(c, { ...st, skin, a: la, b: lb, k: lk, h });
    const f = sc.touch?.(t); if (f) finger(c, ...f); c.restore();
  } else sc.draw(c, t, sc.d);
}
