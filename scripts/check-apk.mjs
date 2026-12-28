// Release checks: no network permission, arm64 engine only with 16 KB pages, all models inside.
import { execFileSync } from "node:child_process";
import { readdirSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";

const root = join(import.meta.dirname, "..");
const apk = process.argv[2] ?? join(root, "android/app/build/outputs/apk/release/app-release.apk");
const sdk = process.env.ANDROID_HOME ?? join(homedir(), "AppData/Local/Android/Sdk");
const tools = join(sdk, "build-tools", readdirSync(join(sdk, "build-tools")).sort().at(-1));
const run = (tool, ...args) =>
  execFileSync(join(tools, tool), args, { encoding: "utf8", maxBuffer: 1 << 28 });

const permissions = run("aapt2", "dump", "permissions", apk);
const files = run("aapt", "list", apk).split(/\r?\n/);
const problems = [];
for (const p of ["INTERNET", "ACCESS_NETWORK_STATE"])
  if (permissions.includes(`android.permission.${p}'`)) problems.push(`has the ${p} permission`);
const libs = files.filter((f) => f.startsWith("lib/"));
if (!libs.includes("lib/arm64-v8a/libektebli.so")) problems.push("the engine is missing");
if (libs.some((f) => !f.startsWith("lib/arm64-v8a/"))) problems.push(`other ABIs: ${libs}`);
for (const m of ["ar.tzf", "en-es-it-pt.tzf", "silero_vad.onnx", "tinylid.bin", "tinypar.tpar"])
  if (!files.includes(`assets/models/${m}.z`)) problems.push(`model missing: ${m}`);
try {
  run("zipalign", "-c", "-P", "16", "4", apk);
} catch {
  problems.push("native libraries are not aligned to 16 KB");
}
if (problems.length) {
  console.error(problems.join("\n"));
  process.exit(1);
}
console.log("APK ok: offline, arm64, models inside");
