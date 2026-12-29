// Downloads the TinyASR models the app bundles (pinned by commit and hash) into the Android assets.
import { createHash } from "node:crypto";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";

const BASE =
  "https://raw.githubusercontent.com/dkaraush/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/models";
const MODELS = {
  "ar.tzf": "5fe1ead077de58c3ad899b9ca8f25bf64797872ca8f8a380d41a8ed927e8cbb4",
  "en-es-it-pt.tzf": "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20",
  "silero_vad.onnx": "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
  "tinylid.bin": "3c5a84e8ef21c8245f07a9fe1f3ea2c0bf1366b2a2db7ecc26668d491ecf8e79",
  "tinypar.tpar": "e8b35212b43fd673de7fd86ced813fe44a2b126132a52b1c394d227e04917f4c",
};

const dir = join(import.meta.dirname, "../android/app/src/main/assets/models");
mkdirSync(dir, { recursive: true });
const sha = (b) => createHash("sha256").update(b).digest("hex");

for (const [name, hash] of Object.entries(MODELS)) {
  // ".z": Android's build tools unpack and rename assets that end in ".gz"
  const file = join(dir, `${name}.z`);
  if (existsSync(file) && sha(readFileSync(file)) === hash) {
    console.log(`ok   ${name}`);
    continue;
  }
  const r = await fetch(`${BASE}/${name}.gz`);
  if (!r.ok) throw new Error(`${name}: HTTP ${r.status}`);
  const bytes = Buffer.from(await r.arrayBuffer());
  if (sha(bytes) !== hash) throw new Error(`${name}: the file does not match its hash`);
  writeFileSync(file, bytes);
  console.log(`got  ${name}`);
}
