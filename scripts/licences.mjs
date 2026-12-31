// Makes public/licences.txt: the notice and the licence texts the app must carry, shown in "About". The result is
// committed; run this after adding or updating a library: node scripts/licences.mjs
import { execFileSync } from "node:child_process";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";

const root = join(import.meta.dirname, "..");
const read = (f) => readFileSync(join(root, f), "utf8");
const get = async (url) => {
  const r = await fetch(url);
  if (!r.ok) throw new Error(`${url}: HTTP ${r.status}`);
  return r.text();
};

// what is linked into the engine; macros and build tools are not in the app
const cargo = (...a) =>
  execFileSync("cargo", a, { cwd: join(root, "native"), encoding: "utf8", maxBuffer: 1 << 26 });
const target = "aarch64-linux-android";
const linked = new Set(
  cargo("tree", "-e", "normal,no-proc-macro", "--prefix", "none", "--target", target, "-f", "{p}")
    .split("\n")
    .map((l) => l.split(" ").slice(0, 2).join(" v").replace("vv", "v")),
);
const crates = JSON.parse(cargo("metadata", "--format-version", "1", "--locked"))
  .packages.filter((p) => p.source && linked.has(`${p.name} v${p.version}`))
  .map((p) => {
    const dir = dirname(p.manifest_path);
    const file = ["LICENSE-MIT", "LICENSE", "COPYRIGHT-RUST.txt"].find((f) =>
      existsSync(join(dir, f)),
    );
    if (!file) throw new Error(`${p.name}: no licence text`);
    return [`${p.name} (Rust)`, readFileSync(join(dir, file), "utf8")];
  });

const parts = [
  [
    "Apache License 2.0: Ektebli, TinyASR, Material Icons, AndroidX, Kotlin, Guava, JSpecify",
    read("LICENSE"),
  ],
  ["Silero VAD", await get("https://raw.githubusercontent.com/snakers4/silero-vad/master/LICENSE")],
  ["libtashkeel", read("native/tashkeel/LICENSE")],
  ["Capacitor", read("node_modules/@capacitor/core/LICENSE")],
  ["IBM Plex Sans Arabic", read("node_modules/@fontsource/ibm-plex-sans-arabic/LICENSE")],
  ["Unicode CLDR", await get("https://www.unicode.org/license.txt")],
  ...crates,
  [
    "Creative Commons (the keyboard's word lists)",
    [
      "CC BY-SA 4.0: https://creativecommons.org/licenses/by-sa/4.0/legalcode",
      "CC BY 4.0: https://creativecommons.org/licenses/by/4.0/legalcode",
      "CC BY 2.0 FR: https://creativecommons.org/licenses/by/2.0/fr/legalcode",
    ].join("\n"),
  ],
];
const line = "=".repeat(40);
const all = [read("NOTICE"), ...parts.map(([name, text]) => `${line}\n${name}\n${line}\n\n${text}`)]
  .map((s) => s.replace(/\r/g, "").replace(/^\n+|\s+$/g, ""))
  .join("\n\n\n");
mkdirSync(join(root, "public"), { recursive: true });
writeFileSync(join(root, "public/licences.txt"), `${all}\n`);
console.log(`${parts.length} licences, ${crates.length} of them Rust crates`);
