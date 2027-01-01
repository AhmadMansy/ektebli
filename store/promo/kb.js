// The keyboard, drawn from the same numbers as kb/Layouts.kt, kb/Skin.kt and kb/KeyboardView.kt (1000 px = 392 dp).
const W = 1000, DP = W / 392, BAR = 38 * DP, ROW = 49 * DP;
const clamp = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x));
const lerp = (a, b, k) => a + (b - a) * k;
const hex = (s) => [1, 3, 5].map((i) => parseInt(s.slice(i, i + 2), 16)).concat(1);
const blend = (a, b, k) => a.map((x, i) => lerp(x, b[i], k));
const css = (c, a = 1) => `rgba(${c[0] | 0},${c[1] | 0},${c[2] | 0},${(c[3] ?? 1) * a})`;
const lum = (c) => { const f = (x) => ((x /= 255) <= 0.03928 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4); return 0.2126 * f(c[0]) + 0.7152 * f(c[1]) + 0.0722 * f(c[2]); };
const WHITE = [255, 255, 255, 1], BLACK = [0, 0, 0, 1];

function own(base, pen) {
  const b = hex(base), dark = lum(b) < 0.35, ink = dark ? WHITE : hex("#161616");
  return { board: b, key: blend(b, WHITE, dark ? 0.14 : 0.72), dim: blend(b, dark ? WHITE : BLACK, 0.07), ink, soft: blend(ink, b, 0.3), pen: hex(pen), onPen: lum(hex(pen)) > 0.4 ? hex("#111111") : WHITE, strip: b, outline: [0, 0, 0, 0], r: 7, marker: hex(dark ? "#8a7100" : "#ffe04a"), record: hex(dark ? "#ff8078" : "#d42f28"), pop: blend(b, WHITE, dark ? 0.2 : 0.9) };
}
const fixed = (o) => ({ outline: [0, 0, 0, 0], r: 7, ...Object.fromEntries(Object.entries(o).map(([k, v]) => [k, typeof v === "string" ? hex(v) : v])) });
const dark = { dim: "#1c2437", ink: "#edf0f7", soft: "#a3aec6", pen: "#8fa4ff", onPen: "#0e1320", marker: "#8a7100", record: "#ff8078", pop: "#35415f" };
const SKINS = {
  classic: fixed({ board: "#dedede", key: "#ffffff", dim: "#ffffff", ink: "#111111", soft: "#666666", pen: "#2346e0", onPen: "#ffffff", strip: "#f1f1f1", outline: "#c4c4c4", r: 4, marker: "#ffe04a", record: "#d42f28", pop: "#ffffff", plain: 1 }),
  light: fixed({ board: "#e6eaf2", key: "#ffffff", dim: "#cdd4e3", ink: "#16213a", soft: "#55607a", pen: "#2346e0", onPen: "#ffffff", strip: "#e6eaf2", marker: "#ffe04a", record: "#d42f28", pop: "#ffffff" }),
  dark: fixed({ ...dark, board: "#141a28", key: "#263048", strip: "#141a28" }),
  black: fixed({ ...dark, board: "#000000", key: "#1c2130", dim: "#10141f", strip: "#000000" }),
  blend: { ...own("#3a4152", "#8fa4ff"), key: [16, 20, 31, 0.55], dim: [16, 20, 31, 0.69], strip: [16, 20, 31, 0.55], photo: 1 },
  forest: own("#0b3d2e", "#ffc857"), night: own("#14213d", "#fca311"), purple: own("#2e1a47", "#f7a8d8"), coffee: own("#3b2a20", "#f0c08a"),
  rose: own("#f8d7e0", "#b3245a"), sand: own("#f0e2c8", "#8a4b14"), mint: own("#cfeee3", "#0b6b57"),
};
const mixSkin = (a, b, k) => (k >= 1 || a === b ? b : k <= 0 ? a : Object.fromEntries(Object.keys(b).map((n) => [n, Array.isArray(b[n]) ? blend(a[n] ?? b[n], b[n], k) : typeof b[n] === "number" ? lerp(a[n] ?? 0, b[n], k) : b[n]])));

// ---- layouts
const K = (l, o = {}) => ({ l, w: 1, ...o });
const A = (act, icon, w = 1, o = {}) => ({ l: "", act, icon, w, dim: !["SPACE", "ENTER"].includes(act), ...o });
const east = [..."١٢٣٤٥٦٧٨٩٠"], west = [..."1234567890"];
const ARABIC = {
  ektebli: [11, 1, "ضصثقفغعهخحج", "شسيبلاتنمكط", "ئءؤردىةوزظ"], windows: [12, 1, "ضصثقفغعهخحجد", "شسيبلاتنمكط", "ئءؤرﻻىةوزظ"],
  asus: [12, 0, "ضصثقفغعهخحج", "شسيبلاتنمكط", "ئءؤرذدىةوزظ"], android: [11, 0, "ضصثقفغعهخحج", "شسيبلاتنمكط", "ذءؤرىةوزظد"],
  iphone: [11, 0, "ضصثقفغعهخحج", "شسيبلاتنمكة", "ءظطذدزروى"], wide: [10, 0, "ضصقفغعهخحج", "شسيبلاتنمك", "طثرذدةوزظ"],
  phonetic: [11, 0, "قشعرتطويهةث", "اسدفغحجكلضظ", "زخصذبنمءى"], azerty: [12, 0, "ضصثقفغعهخحجد", "شسيبلاتنمكطذ", "ئءؤرﻻىةوزظ"],
  alphabet: [11, 0, "زرذدخحجثتبا", "كقفغعظطضصشس", "ىةءيوهنمل"], tablet: [13, 0, "ضصثقفغعهخحج", "شسيبلاتنمكطد", "ئءؤرذىةوزظ"],
  invented: [11, 0, "ضزقفونكهذىظ", "طةدريالتشغء", "ثخجحبمعسصئ"],
};
const del = (w) => A("DELETE", "backspace", w), enter = (w) => A("ENTER", "enter", w), gap = (w) => ({ act: "GAP", l: "", w });
const bottom = (code, comma, ent = true) => [K(code, { act: "LANG", dim: 1, hint: "‥" }), K("1@#", { act: "SYM", dim: 1, mic: 1 }), K(comma, { hint: "…" }), A("SPACE", "space", ent ? 4.3 : 6.3), K(".", { hint: "…" }), ...(ent ? [enter(2)] : [])];
const pad = (keys, n, left) => { const s = n - keys.reduce((a, k) => a + k.w, 0); return s <= 0.01 ? keys : left ? [...keys, gap(s)] : [gap(s / 2), ...keys, gap(s / 2)]; };
const cache = {};
function layout(name) {
  if (cache[name]) return cache[name];
  let rows;
  if (ARABIC[name]) {
    const [n, dhal, ...r] = ARABIC[name], tab = name === "tablet";
    let top = east.map((d) => K(d)); if (dhal) top = [K("ذ"), ...top]; if (tab) top.push(del(3));
    rows = [pad(top, n, dhal)];
    r.forEach((s, i) => {
      let k = [...s].map((c) => K(c === "ﻻ" ? "لا" : c));
      if (i === 0 && (tab || name === "asus")) k.push(K("ً", { w: n - 11 }));
      if (i === 1 && tab) k = [K("Tab", { act: "TAB", dim: 1 }), ...k];
      if (i === 2) k.push((tab ? enter : del)(n - k.length));
      rows.push(pad(k, n, dhal));
    });
    rows.push(bottom("Ar", "،", !tab));
  } else if (name === "keypad") {
    const f = ["ب ت ة ث", "ا ء", "س ش ص ض", "د ذ ر ز", "ج ح خ", "ن ه و ي", "ف ق ك ل م", "ط ظ ع غ"].map((l, i) => K(l, { hint: east[i + 1] }));
    rows = [[K("؟", { hint: "١" }), f[0], f[1], del(0.7)], [...f.slice(2, 5), K("٠", { w: 0.7 })], [...f.slice(5, 8), K("-", { w: 0.7, hint: "…" })], bottom("Ar", "،")];
  } else if (name === "en") {
    const c = { q: "[", w: "]", p: "+", h: ":", j: ";", k: '"', l: "'", v: "_", b: "-", n: "?", m: "/" }, L = (s) => [...s].map((x) => K(x, { hint: c[x] }));
    rows = [west.map((d, i) => K(d, { hint: "!@#$%^&*()"[i] })), L("qwertyuiop"), pad(L("asdfghjkl"), 10), [A("SHIFT", "shift", 1.5), ...L("zxcvbnm"), del(1.5)], bottom("En", ",")];
  } else if (name === "numpad") {
    const d = (s) => K(s, { w: 1.6, big: 1 });
    rows = [[K("+"), d("1"), d("2"), d("3"), K(",")], [K("("), d("4"), d("5"), d("6"), K(";", { hint: ":" })], [K(")", { hint: "-" }), d("7"), d("8"), d("9"), del(1)], [K(".", { hint: "/" }), K("*", { w: 1.6, big: 1 }), d("0"), K("#", { w: 1.6, big: 1 }), enter(1)]];
  } else if (name === "control") {
    const s = (l, act) => K(l, { act, say: 1 });
    rows = [[s("قص", "CUT"), A("UNDO", "undo"), A("UP", "up", 1, { dim: 0 }), A("REDO", "redo"), del(1)], [s("نسخ", "COPY"), A("LEFT", "left", 1, { dim: 0 }), s("تحديد", "SELECT"), A("RIGHT", "right", 1, { dim: 0 }), s("تحديد الكل", "ALL")],
      [s("لصق", "PASTE"), A("WL", "word_left"), A("DOWN", "down", 1, { dim: 0 }), A("WR", "word_right"), A("SPACE", "space", 1)], [A("ABC", "letters", 1, { dim: 0 }), A("HOME", "home", 1.5, { dim: 0 }), A("END", "end", 1.5, { dim: 0 }), enter(1)]];
  } else if (name === "computer") {
    const t = (l, w) => K(l, { act: l, w, dim: 1 });
    rows = [[t("Esc", 1.2), t("Tab", 1.2), t("Ctrl", 1.3), t("Alt", 1.2), K("|", { hint: "\\" }), A("LEFT", "left"), A("UP", "up"), A("DOWN", "down"), A("RIGHT", "right")], ...layout("ektebli")];
  }
  return (cache[name] = rows);
}
/** Where every key lies: a map from its name to its key and box. */
function rects(rows, h) {
  const out = new Map(), side = 2 * DP, w = W - 2 * side, rh = h / rows.length, gx = 1.5 * DP, gy = 4 * DP;
  rows.forEach((row, r) => {
    const u = w / row.reduce((a, k) => a + k.w, 0); let x = side;
    for (const k of row) {
      let id = k.act ?? k.l; while (out.has(id)) id += "'";
      if (k.act !== "GAP") out.set(id, { k, x: x + gx, y: BAR + r * rh + gy, w: k.w * u - 2 * gx, h: rh - 2 * gy, letters: rows.length > 4 || rows[0][0].l === "؟" });
      x += k.w * u;
    }
  });
  return out;
}

// ---- drawing
const paths = {};
function icon(c, name, x, y, s, color) {
  const i = ICONS[name]; if (!i) throw Error("icon " + name);
  const z = (2 * s) / i.h; c.save(); c.translate(x - (i.w * z) / 2, y - s); c.scale(z, z); c.lineCap = c.lineJoin = "round";
  i.p.forEach((p, n) => { const q = (paths[name + n] ??= new Path2D(p.d)); if (p.s) { c.strokeStyle = color; c.lineWidth = p.sw; c.stroke(q); } if (p.f) { c.fillStyle = color; c.fill(q); } });
  c.restore();
}
const rr = (c, x, y, w, h, r) => { c.beginPath(); c.roundRect(x, y, Math.max(0, w), Math.max(0, h), Math.min(r, Math.max(0, w) / 2, Math.max(0, h) / 2)); };
/** A soft shadow under a box, drawn once per size and kept: blurring is slow. */
const shades = {};
function shade(c, x, y, w, h, r, blur, dy, a) {
  const k = [w, h, r, blur].map(Math.round).join(), m = blur * 1.5;
  const im = (shades[k] ??= (() => { const o = new OffscreenCanvas(Math.ceil((w + 2 * m) / 2), Math.ceil((h + 2 * m) / 2)), q = o.getContext("2d"); q.scale(0.5, 0.5); q.shadowColor = "#000"; q.shadowBlur = blur / 2; q.shadowOffsetX = 5000; rr(q, m - 10000, m, w, h, r); q.fill(); return o; })());
  c.save(); c.globalAlpha *= a; c.drawImage(im, x - m, y - m + dy, w + 2 * m, h + 2 * m); c.restore();
}
const isAr = (s) => /[\u0600-\u06ff\ufe70-\ufeff]/.test(s);
function text(c, s, x, y, size, color, { weight = 400, font = "KB", align = "center", max = 1e9, dir } = {}) {
  c.font = `${weight} ${size}px ${font}`; c.direction = dir ?? (isAr(s) ? "rtl" : "ltr"); c.textAlign = align; c.textBaseline = "alphabetic"; c.fillStyle = color;
  const w = c.measureText(s).width; if (w > max) c.font = `${weight} ${(size * max) / w}px ${font}`;
  c.fillText(s, x, y); return Math.min(w, max);
}
/** Centred on y by the font's own ascent and descent, like Android does. */
function mid(c, s, x, y, size, color, o = {}) { c.font = `${o.weight ?? 400} ${size}px ${o.font ?? "KB"}`; const m = c.measureText(s), k = o.max && m.width > o.max ? o.max / m.width : 1; return text(c, s, x, y + ((m.fontBoundingBoxAscent - m.fontBoundingBoxDescent) / 2) * k, size, color, o); }

function drawKey(c, b, skin, press = 0, alpha = 1, grow = 1) {
  const { k } = b, strong = k.act === "ENTER" && !skin.plain, ink = strong ? skin.onPen : skin.ink;
  c.save(); c.globalAlpha *= alpha; const cx = b.x + b.w / 2, cy = b.y + b.h / 2;
  c.translate(cx, cy); const z = grow * (1 - 0.1 * press); c.scale(z, z); c.translate(-cx, -cy);
  rr(c, b.x, b.y, b.w, b.h, skin.r * DP); c.fillStyle = css(strong ? skin.pen : k.dim ? skin.dim : skin.key); c.fill();
  if (skin.outline[3] > 0.02) { c.strokeStyle = css(skin.outline); c.lineWidth = 0.7 * DP; c.stroke(); }
  if (press > 0.01) { c.fillStyle = css(skin.pen, 0.55 * press); c.fill(); }
  if (k.icon) {
    icon(c, k.icon, cx, cy, Math.min(12 * DP, b.h * 0.34), css(ink));
    if (k.act === "SPACE" && b.w > 300) { mid(c, "◂", b.x + 12 * DP, cy, 13 * DP, css(skin.soft)); mid(c, "▸", b.x + b.w - 12 * DP, cy, 13 * DP, css(skin.soft)); text(c, b.next ?? "En", b.x + b.w - 12 * DP, b.y + 11 * DP, 10.5 * DP, css(skin.soft)); }
  } else {
    const s = k.l === "ً" ? "ـً" : k.l, size = k.act ? 14 : k.big ? 26 : b.letters ? 22 : 21;
    mid(c, s, cx, cy, Math.min(size * DP, b.h * 0.62), css(ink), { weight: k.act ? 700 : 400, max: b.w - 4 * DP });
    if (k.hint) text(c, k.hint, b.x + b.w - 7 * DP, "…‥".includes(k.hint) ? b.y + 9 * DP : b.y + b.h - 4 * DP, 10.5 * DP, css(skin.soft), { dir: "ltr" });
    if (k.mic) icon(c, "mic", b.x + b.w - 7.5 * DP, b.y + 7.5 * DP, 5.5 * DP, css(skin.soft));
  }
  c.restore();
}

const BARTOOLS = ["hide", "emoji", "123", "control", "clipboard", "mic", "menu"];
const toolX = (i) => (i ? 50 * DP + ((i - 0.5) * (W - 50 * DP)) / 6 : 25 * DP);
const itemX = (i, n) => 90 * DP + ((i + 0.5) * (W - 90 * DP)) / n;
/** bar: null = tools, {items:[…], strong, k, press} = suggestions, {query, found} = a search */
function drawBar(c, skin, bar, tool) {
  c.fillStyle = css(skin.strip); c.fillRect(0, 0, W, BAR); const y = BAR / 2;
  if (bar?.query != null) {
    icon(c, "close", 20 * DP, y, 11 * DP, css(skin.ink));
    mid(c, bar.query || "ابحث عن إيموجي", bar.query ? 92 * DP : 140 * DP, y, 15 * DP, css(bar.query ? skin.ink : skin.soft));
    bar.found.forEach((e, i) => { const k = bar.pop?.(i) ?? 1; if (k > 0.01) mid(c, e, (172 + i * 40) * DP, y, 24 * DP * k, "#000", { font: "Emo" }); });
  } else if (bar?.items) {
    icon(c, "hide", 25 * DP, y, 12 * DP, css(skin.plain ? skin.soft : skin.ink)); icon(c, "tools", 70 * DP, y, 12 * DP, css(skin.soft));
    bar.items.forEach((s, i) => {
      const n = bar.items.length, k = bar.pop?.(i) ?? 1, p = bar.press?.[i] ?? 0, w = (W - 90 * DP) / n; if (k < 0.01) return;
      if (p > 0.01) { rr(c, itemX(i, n) - w / 2 + 6, 6, w - 12, BAR - 12, 10 * DP); c.fillStyle = css(skin.pen, 0.35 * p); c.fill(); }
      c.save(); c.globalAlpha *= clamp(k); c.translate(itemX(i, n), y); c.scale(k, k);
      mid(c, s, 0, 0, (bar.small ? 15 : 17) * DP * (bar.big ?? 1), css(i === bar.strong ? skin.pen : skin.ink), { weight: i === bar.strong ? 700 : 400, max: w - 12 * DP }); c.restore();
    });
  } else BARTOOLS.forEach((n, i) => icon(c, n, toolX(i), y, 12 * DP * (tool === i ? 1.15 : 1), css(tool === i ? skin.pen : skin.plain ? skin.soft : skin.ink)));
}

function button(c, skin, x, y, w, h, label, { ic, color, press = 0, size = 14, font } = {}) {
  rr(c, x, y, w, h, 10 * DP); c.fillStyle = color ?? css(skin.key); c.fill(); if (press) { c.fillStyle = css(skin.pen, 0.45 * press); c.fill(); }
  if (ic) icon(c, ic, x + w / 2, y + h / 2, 12 * DP, css(skin.ink)); else mid(c, label, x + w / 2, y + h / 2, size * DP, css(skin.ink), { max: w - 20, font });
}
const PANELS = {
  voice(c, s, h, p) {
    mid(c, p.status ?? "تكلّم الآن", W / 2, BAR + 15 * DP, 15 * DP, css(s.soft));
    const top = BAR + 30 * DP, bot = h - 52 * DP, size = Math.min(124 * DP, bot - top), r = size * 0.32, x = W / 2, y = (top + bot) / 2;
    if (p.on) { c.beginPath(); c.arc(x, y, r + (size / 2 - r) * (0.15 + 0.85 * p.level) * 1.25, 0, 7); c.fillStyle = css(s.marker); c.fill(); }
    c.beginPath(); c.arc(x, y, r, 0, 7); c.fillStyle = css(p.on ? s.record : s.pen); c.fill(); icon(c, p.on ? "stop" : "mic", x, y, r * 0.52, css(s.onPen));
    let at = 0; const all = 8.2; [[1.3, "", "letters"], [1.1, "ع"], [3.2, ""], [1.3, "", "backspace"], [1.3, "", "enter"]].forEach(([w, l, ic]) => { const u = W / all; button(c, s, at * u + 8, bot + 8, w * u - 16, 52 * DP - 16, l, { ic, size: 17 }); at += w; });
  },
  clips(c, s, h, p) {
    let y = BAR;
    p.rows.forEach((r, i) => {
      const k = p.pop?.(i) ?? 1, rh = 48 * DP; c.save(); c.globalAlpha *= clamp(k); c.translate((1 - k) * 300, 0);
      c.fillStyle = css(s.key); c.fillRect(0, y, W, rh - 3); if (p.press?.[i]) { c.fillStyle = css(s.pen, 0.3 * p.press[i]); c.fillRect(0, y, W, rh - 3); }
      icon(c, "close", W - 22 * DP, y + rh / 2, 12 * DP, css(s.ink)); icon(c, r.pin ? "pinned" : "pin", W - 66 * DP, y + rh / 2, 12 * DP, css(r.pin ? s.pen : s.ink));
      mid(c, r.t, W - 100 * DP, y + rh / 2, 15 * DP, css(s.ink), { align: "right" }); c.restore(); y += rh;
      if (r.code) { const kk = p.code ?? 1; c.save(); c.globalAlpha *= clamp(kk); button(c, s, 16, y + 8, 110 * DP, 34 * DP, r.code, { press: p.codePress, size: 15 }); c.restore(); y += 42 * DP; }
    });
    const f = h - 46 * DP, w = W / 3; button(c, s, 8, f + 8, w - 16, 46 * DP - 16, "", { ic: "letters" }); button(c, s, w + 8, f + 8, w - 16, 46 * DP - 16, "", { ic: "search" }); button(c, s, 2 * w + 8, f + 8, w - 16, 46 * DP - 16, "حذف الكل ما عدا المثبّت", { size: 13 });
  },
  tools(c, s, h, p) {
    mid(c, p.note ?? "على النص المحدد، أو على الكل", W / 2, BAR + 14 * DP, 13 * DP, css(s.soft));
    const top = BAR + 28 * DP, rh = (h - top) / 4, L = [["إزالة التشكيل", "إضافة التشكيل"], ["أرقام: 123 ← ١٢٣", "أرقام: ١٢٣ ← 123"], ["aa ← Aa ← AA", "وصل السطور المقطوعة"]];
    L.forEach((two, r) => two.forEach((l, i) => button(c, s, (i * W) / 2 + 8, top + r * rh + 8, W / 2 - 16, rh - 16, l, { press: p.press?.[r * 2 + i] ?? 0, size: 16 }))); button(c, s, 8, top + 3 * rh + 8, W - 16, rh - 16, "", { ic: "letters" });
  },
  phrases(c, s, h, p) {
    ["العمل", "عام"].forEach((l, i) => button(c, s, W - (2 - i) * 190 + 8, BAR + 8, 174, 40 * DP - 12, l, { color: i ? css(s.key) : "transparent" }));
    p.rows.forEach((r, i) => { const k = p.pop?.(i) ?? 1, y = BAR + 42 * DP + i * 46 * DP; c.save(); c.globalAlpha *= clamp(k); c.translate((1 - k) * 260, 0); rr(c, 10, y, W - 20, 42 * DP, 10 * DP); c.fillStyle = css(s.key); c.fill(); if (p.press?.[i]) { c.fillStyle = css(s.pen, 0.4 * p.press[i]); c.fill(); } mid(c, r, W - 12 * DP - 10, y + 21 * DP, 15 * DP, css(s.ink), { align: "right" }); c.restore(); });
    const f = h - 46 * DP; button(c, s, 8, f + 8, W / 2 - 16, 46 * DP - 16, "", { ic: "letters" }); button(c, s, W / 2 + 8, f + 8, W / 2 - 16, 46 * DP - 16, "تعديل");
  },
};

const slab = (rows) => BAR + rows * ROW;
/** st: {skin, a, b, k (from content a to b), h, bar, tool, press:{id:0..1}, pop, slider, trail, panel, hand, handle, scatter} */
function drawKeyboard(c, st) {
  const s = st.skin, h = st.h ?? slab(5), hand = st.hand ?? 0;
  c.save();
  c.save(); shade(c, 0, 0, W, h + (st.handle ?? 0) * 30 * DP, 46, 70, 34, st.shade ?? 0.35); rr(c, 0, 0, W, h + (st.handle ?? 0) * 30 * DP, 46); c.fillStyle = css([...s.board.slice(0, 3), 1]); c.fill(); c.restore();
  rr(c, 0, 0, W, h + (st.handle ?? 0) * 30 * DP, 46); c.save(); c.clip();
  if (s.photo) { const q = h; for (const [x, y, col] of [[0, 0, "0,60,200"], [1, 0, "200,60,67"], [0, 1, "0,210,200"], [1, 1, "200,210,67"]]) { const g = c.createRadialGradient(x * W, y * q, 0, x * W, y * q, W * 0.95); g.addColorStop(0, `rgba(${col},${s.photo})`); g.addColorStop(1, `rgba(${col},0)`); c.fillStyle = g; c.fillRect(0, 0, W, q); } }
  if (hand) { const x = 0.1 * W * hand; c.save(); c.globalAlpha *= hand; icon(c, "left", x, h * 0.45, 12 * DP, css(s.ink)); icon(c, "expand", x, h * 0.6, 12 * DP, css(s.ink)); c.restore(); c.translate(0.2 * W * hand, 0); c.scale(1 - 0.2 * hand, 1); }
  const k = st.k ?? 1, keysA = st.a && !PANELS[st.a], keysB = !PANELS[st.b];
  const draw = (name, al) => { if (PANELS[name] && al > 0.01) { c.save(); c.globalAlpha *= al; c.translate(0, (1 - al) * 50); PANELS[name](c, s, h, st.panel?.[name] ?? {}); c.restore(); } };
  if (k < 1 && st.a) draw(st.a, 1 - k);
  const RB = keysB ? rects(layout(st.b), h - BAR) : new Map(), RA = k < 1 && keysA ? rects(layout(st.a), (st.ha ?? h) - BAR) : new Map();
  for (const [id, a] of RA) if (!RB.has(id)) drawKey(c, a, s, 0, clamp(1 - k * 1.6), lerp(1, 0.3, k));
  const held = [];
  for (const [id, b0] of RB) {
    const a = RA.get(id); let b = b0, al = 1, z = 1;
    if (k < 1) { if (a) b = { ...(k < 0.5 ? a : b0), x: lerp(a.x, b0.x, k), y: lerp(a.y, b0.y, k), w: lerp(a.w, b0.w, k), h: lerp(a.h, b0.h, k) }; else { al = clamp(k * 1.4); z = lerp(0.3, 1, k); } }
    b.next = st.next;
    const sc = st.scatter?.(id, b); if (sc) { held.push([b, sc]); continue; }
    drawKey(c, b, s, st.press?.[id] ?? 0, al, z);
  }
  if (keysB && st.trail?.length > 1) { c.lineCap = c.lineJoin = "round"; c.strokeStyle = css(s.pen, 0.8); const T = st.trail; for (let i = 1; i < T.length; i++) { c.lineWidth = 7 * DP * (0.35 + (0.95 * i) / T.length); c.globalAlpha = 0.25 + (0.75 * i) / T.length; c.beginPath(); c.moveTo(...T[i - 1]); c.lineTo(...T[i]); c.stroke(); } c.globalAlpha = 1; }
  draw(st.b, k);
  if (st.slider) { // the delete key as a handle on its row
    const d = RB.get("DELETE"), L = 5 * DP, x = clamp(d.x + d.w / 2 - st.slider.dx, L + d.w / 2, W), area = (from, col) => { rr(c, from, d.y, d.x + d.w - from, d.h, 7 * DP); c.fillStyle = css(s.board); c.fill(); c.fillStyle = col; c.fill(); };
    c.globalAlpha = st.slider.a; area(L, css(s.soft, 0.25)); area(x - d.w / 2, css(s.pen, 0.25));
    for (let i = 1, q = d.x + d.w / 2 - 16 * DP; q > L + 20; q -= 26 * DP, i++) { const tall = d.h * (i % 4 ? 0.1 : 0.2); rr(c, q - 3, d.y + d.h / 2 - tall, 6, 2 * tall, 3); c.fillStyle = css(q > x ? s.pen : s.soft, 0.6); c.fill(); }
    rr(c, x - d.w / 2, d.y, d.w, d.h, 7 * DP); c.fillStyle = css(s.pen); c.fill(); icon(c, "backspace", x, d.y + d.h / 2, 12 * DP, css(s.onPen)); c.globalAlpha = 1;
  }
  drawBar(c, s, st.bar, st.tool);
  c.restore();
  if (st.handle > 0.01) { c.save(); c.globalAlpha *= st.handle; icon(c, "drag", W / 2, h + 15 * DP, 12 * DP, css(s.soft)); icon(c, "expand", W - 28 * DP, h + 15 * DP, 11 * DP, css(s.ink)); c.restore(); }
  // the enlarged letter over a pressed key
  for (const [id, p] of Object.entries(st.press ?? {})) { const b = RB.get(id); if (!b || p < 0.05 || b.k.act || st.noPop) continue; const w = Math.max(b.w, 44 * DP), ph = 54 * DP, x = clamp(b.x + b.w / 2 - w / 2, 0, W - w), y = b.y - ph - 4 * DP; c.save(); c.globalAlpha *= clamp(p * 2); c.translate(x + w / 2, b.y); const z = 0.7 + 0.3 * clamp(p * 1.5); c.scale(z, z); c.translate(-x - w / 2, -b.y); c.shadowColor = "#0006"; c.shadowBlur = 26; c.shadowOffsetY = 8; rr(c, x, y, w, ph, 10 * DP); c.fillStyle = css(s.pop); c.fill(); c.shadowColor = "transparent"; mid(c, b.k.l, x + w / 2, y + ph / 2, 30 * DP, css(s.ink)); c.restore(); }
  for (const [b, sc] of held) { c.save(); c.translate(b.x + b.w / 2 + sc.x, b.y + b.h / 2 + sc.y); c.rotate(sc.r); c.scale(sc.z, sc.z); c.translate(-b.x - b.w / 2, -b.y - b.h / 2); c.shadowColor = `rgba(0,0,0,${0.3 * sc.s})`; c.shadowBlur = 30; c.shadowOffsetY = 16; drawKey(c, b, s, 0, sc.a); c.restore(); }
  c.restore();
}
