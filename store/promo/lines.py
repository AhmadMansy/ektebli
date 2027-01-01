"""The narrator's recordings (voice/*.mp3) made ready for the long film: a little faster, pauses shortened, one after another
in one file, and where each line and pause is (lines.js). python lines.py <ffmpeg> <narration.wav>"""
import glob, json, os, subprocess, sys, wave
import numpy as np
R, TEMPO, PAUSE, out, parts, at = 48000, 1.22, 0.15, {}, [], 0
H = R // 100
for f in sorted(glob.glob("voice/*.mp3")):
    x = np.frombuffer(subprocess.run([sys.argv[1], "-v", "error", "-i", f, "-af", f"atempo={TEMPO}", "-ac", "1", "-ar", str(R), "-f", "s16le", "-"], capture_output=True, check=True).stdout, "<i2").astype(float)
    x = x[:len(x) // H * H]; e = np.sqrt((x.reshape(-1, H) ** 2).mean(1)); loud = e > e.max() * 0.03
    a, b = np.flatnonzero(loud)[[0, -1]]; runs, i = [], a  # stretches of speech, with the quiet ends of words kept
    while i <= b:
        j = i
        while j <= b and loud[j:j + 12].any(): j += 1
        runs.append((max(0, i - 3), min(len(e), j + 5))); i = j
        while i <= b and not loud[i]: i += 1
    y, pauses = np.zeros(0), []
    for n, (i, j) in enumerate(runs):
        s = x[i * H:j * H].copy(); k = min(240, len(s)); s[:k] *= np.linspace(0, 1, k); s[-k:] *= np.linspace(1, 0, k)
        if n: y = np.concatenate([y, np.zeros(int((PAUSE - 0.08) * R))]); pauses.append(round(len(y) / R, 2))
        y = np.concatenate([y, s])
    y *= 0.15 * 32767 / np.sqrt((y[np.abs(y) > 600] ** 2).mean())
    out[os.path.basename(f)[:-4]] = dict(at=round(at / R, 4), d=round(len(y) / R, 3), pauses=pauses); parts += [y, np.zeros(R // 10)]; at += len(y) + R // 10
w = wave.open(sys.argv[2], "wb"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(R); w.writeframes(np.clip(np.concatenate(parts), -32767, 32767).astype("<i2").tobytes()); w.close()
open("lines.js", "w", encoding="utf8", newline="\n").write("// made by lines.py\nconst LINES = " + json.dumps(out) + ";\n")
print("total", round(sum(v["d"] for v in out.values()), 1), {k: len(v["pauses"]) for k, v in out.items()})
