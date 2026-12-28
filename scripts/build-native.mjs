// Builds the Rust engine for Android into android/app/src/main/jniLibs. `--emulator` also builds x86_64.
import { execFileSync } from "node:child_process";
import { copyFileSync, existsSync, mkdirSync, readdirSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";

const root = join(import.meta.dirname, "..");
const sdk = process.env.ANDROID_HOME ?? join(homedir(), "AppData/Local/Android/Sdk");
const ndk =
  process.env.ANDROID_NDK_HOME ?? join(sdk, "ndk", readdirSync(join(sdk, "ndk")).sort().at(-1));
const win = process.platform === "win32";
const host = win ? "windows-x86_64" : `${process.platform}-x86_64`;
const bin = join(ndk, "toolchains/llvm/prebuilt", host, "bin");
const API = 24;

const targets = [["aarch64-linux-android", "arm64-v8a", "src/main"]];
// x86_64 is only for the emulator: debug builds only, so release APKs stay arm64
if (process.argv.includes("--emulator"))
  targets.push(["x86_64-linux-android", "x86_64", "src/debug"]);

for (const [target, abi, set] of targets) {
  const linker = join(bin, `${target}${API}-clang${win ? ".cmd" : ""}`);
  if (!existsSync(linker)) throw new Error(`NDK clang not found: ${linker}`);
  const key = target.toUpperCase().replaceAll("-", "_");
  execFileSync("cargo", ["build", "--release", "--lib", "--target", target], {
    cwd: join(root, "native"),
    stdio: "inherit",
    env: { ...process.env, [`CARGO_TARGET_${key}_LINKER`]: linker },
  });
  const out = join(root, "android/app", set, "jniLibs", abi);
  mkdirSync(out, { recursive: true });
  copyFileSync(
    join(root, "native/target", target, "release/libektebli.so"),
    join(out, "libektebli.so"),
  );
  console.log(`${abi} -> ${out}`);
}
