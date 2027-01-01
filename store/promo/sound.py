"""Every sound of the film, made here from sine waves and noise: python sound.py events.json voice.wav out.wav [narration.wav]"""
import json, sys, wave
import numpy as np
from scipy.signal import butter, sosfilt, fftconvolve, resample_poly
R = 48000
events = json.load(open(sys.argv[1], encoding="utf8")); length = events["length"]
rng = np.random.default_rng(5)
T = lambda d: np.arange(int(d * R)) / R
noise = lambda d: rng.standard_normal(int(d * R))
def band(x, lo, hi, n=2): return sosfilt(butter(n, [lo, min(hi, R / 2 - 100)], "band", fs=R, output="sos"), x)
def low(x, f, n=2): return sosfilt(butter(n, f, "low", fs=R, output="sos"), x)
def high(x, f, n=2): return sosfilt(butter(n, f, "high", fs=R, output="sos"), x)
def dec(d, k, a=0.001): t = T(d); return np.exp(-t / k) * np.clip(t / a, 0, 1)
def sweep(f0, f1, d, k=1.0): t = T(d); f = f0 * (f1 / f0) ** ((t / d) ** k); return np.sin(2 * np.pi * np.cumsum(f) / R)
def add(*xs):
    out = np.zeros(max(int(a * R) + len(x) for a, x in xs))
    for a, x in xs: out[int(a * R):int(a * R) + len(x)] += x
    return out
def moving(d, f0, f1, width=0.9, shape=0.5):
    """Noise whose colour slides from f0 to f1, rising then falling: air."""
    n = int(d * R); x = noise(d); out = np.zeros(n); hop = 1024; win = np.hanning(2 * hop)
    for i in range(0, n, hop):
        k = i / n; f = f0 * (f1 / f0) ** k; a = max(0, i - hop); b = min(n, i + hop); seg = x[max(0, a - 512):b]
        y = band(seg, max(40, f * (1 - width / 2)), f * (1 + width))[-(b - a):]; out[a:b] += y * win[a - i + hop:b - i + hop]
    k = np.arange(n) / n; env = np.where(k < shape, (k / shape) ** 2, ((1 - k) / (1 - shape)) ** 1.6); return out * env / (np.abs(out).max() + 1e-9)
PENTA = [0, 2, 4, 7, 9]
note = lambda i, root=587.33: root * 2 ** ((12 * (i // 5) + PENTA[i % 5]) / 12)
def bell(f, d=0.9, k=0.22): return sum(a * np.sin(2 * np.pi * f * m * T(d)) * dec(d, k / (1 + 0.6 * i)) for i, (m, a) in enumerate([(1, 1), (2.0, 0.35), (3.01, 0.18), (5.4, 0.07)]))

def key(n, space=False):
    v = 1 + 0.07 * np.sin(n * 2.4); f = (150 if space else 210) * v
    down = band(noise(0.03), 1700 * v, 6500 * v) * dec(0.03, 0.0035, 0.0003) * 0.55
    body = np.sin(2 * np.pi * f * T(0.07)) * dec(0.07, 0.016) * 0.75 + band(noise(0.07), 380, 1100) * dec(0.07, 0.010) * 0.5
    up = band(noise(0.02), 2600 * v, 8000) * dec(0.02, 0.0025, 0.0003) * 0.20
    return add((0, down), (0, body), (0.052, up))
def boom(f=52, d=0.9, k=0.24, click=0.5): return sweep(f * 3.2, f, d, 0.28) * dec(d, k, 0.002) + low(noise(d), 260) * dec(d, 0.06) * 1.2 + band(noise(d), 900, 4000) * dec(d, 0.006) * click
def make(name, n, d):
    if name == "key": return key(n)
    if name == "space": return key(n, True) * 1.1
    if name == "tap": return add((0, np.sin(2 * np.pi * 320 * T(0.08)) * dec(0.08, 0.014)), (0, band(noise(0.03), 1500, 5000) * dec(0.03, 0.004) * 0.5))
    if name == "tick": return band(noise(0.02), 3000, 9000) * dec(0.02, 0.0022, 0.0002) * 0.6 + np.sin(2 * np.pi * (1500 + 60 * (n % 7)) * T(0.02)) * dec(0.02, 0.003) * 0.4
    if name == "ratchet": return add((0, key(n) * 0.9), (0, np.sin(2 * np.pi * (380 - 55 * n) * T(0.1)) * dec(0.1, 0.03) * 0.5))
    if name == "pop": f = note(n % 10, 440); return add((0, sweep(f * 0.55, f * 1.25, 0.11, 0.5) * dec(0.11, 0.030, 0.002)), (0, band(noise(0.02), 2000, 6000) * dec(0.02, 0.002) * 0.15))
    if name == "ding": return add((0, bell(note(5)) * 0.55), (0.07, bell(note(7)) * 0.55))
    if name == "chime": return bell(note(4 + n), 0.7, 0.16) * 0.6
    if name == "sparkle": return add(*[(i * 0.045, bell(note(8 + i + i // 3), 0.7, 0.13) * (0.42 - 0.035 * i)) for i in range(8)])
    if name == "whoosh": return moving(0.5, 320, 2600, 0.8, 0.42) + 0.35 * moving(0.5, 3500, 9000, 0.6, 0.4)
    if name == "swipe": return moving(0.3, 900, 3800, 0.7, 0.45)
    if name == "slide": return moving(0.2, 1500 + 150 * n, 4200, 0.7, 0.35) * 0.8
    if name == "flick": return add((0, moving(0.16, 1200, 7000, 0.8, 0.6)), (0.1, key(3) * 0.8))
    if name == "glide": t = T(d); return (moving(d, 1100, 2400, 0.7, 0.5) * 0.5 + np.sin(2 * np.pi * np.cumsum(300 + 260 * t / d + 30 * np.sin(2 * np.pi * 5 * t)) / R) * np.sin(np.pi * t / d) ** 0.7 * 0.28)
    if name == "marker": x = moving(0.32, 1400, 3200, 0.9, 0.3); t = T(0.32); return x * (0.75 + 0.25 * np.sin(2 * np.pi * 46 * t))  # felt on paper
    if name == "strike": return add((0, moving(0.16, 2500, 900, 0.9, 0.25)), (0.09, boom(80, 0.25, 0.05, 0.9) * 0.6))
    if name == "slam": return add((0, boom(58, 0.7, 0.16, 0.9)), (0, band(noise(0.25), 300, 2400) * dec(0.25, 0.035) * 0.8))
    if name == "boom": return boom()
    if name == "thud": return boom(78 + 9 * n, 0.4, 0.085, 0.7)
    if name == "snap": return add((0, band(noise(0.03), 1200, 5200) * dec(0.03, 0.004, 0.0003) * 0.8), (0, np.sin(2 * np.pi * note(n % 12, 220) * T(0.09)) * dec(0.09, 0.018) * 0.55))
    if name == "shuffle": return add((0, moving(0.15, 1000, 3600, 0.8, 0.6) * 0.7), *[(0.055 + i * 0.016, key(n + i) * (0.55 - 0.08 * i)) for i in range(4)])
    if name == "shutter": return add((0, band(noise(0.03), 1800, 7000) * dec(0.03, 0.005, 0.0003)), (0.034, band(noise(0.04), 900, 4200) * dec(0.04, 0.008, 0.0003) * 0.9), (0, bell(note(n), 0.35, 0.08) * 0.42))
    if name == "switch": return add((0, key(1)), (0.045, key(5) * 0.7), (0, sweep(260 + 50 * n, 520 + 60 * n, 0.1) * dec(0.1, 0.03) * 0.4))
    if name == "toggle": return add((0, key(2)), (0.03, bell(note(2), 0.3, 0.06) * 0.5), (0.11, bell(note(4), 0.4, 0.09) * 0.6))
    if name == "recon": return add((0, bell(note(2, 440), 0.25, 0.07) * 0.6), (0.09, bell(note(5, 440), 0.35, 0.09) * 0.6))
    if name == "recoff": return add((0, bell(note(5, 440), 0.25, 0.07) * 0.6), (0.09, bell(note(2, 440), 0.35, 0.09) * 0.6))
    if name == "suck": return sweep(700 - 40 * n, 130, 0.2, 0.8) * np.linspace(0.25, 1, int(0.2 * R)) * dec(0.2, 0.5) * 0.55 + moving(0.2, 3800, 500, 0.9, 0.8) * 0.6
    if name == "unsuck": return sweep(140, 760, 0.24, 0.8) * dec(0.24, 0.12, 0.004) * 0.6 + moving(0.24, 500, 4200, 0.9, 0.3) * 0.5
    if name == "stretch": return sweep(170 + 60 * n, 340 + 130 * n, 0.17, 0.7) * dec(0.17, 0.07, 0.006) * 0.8
    if name == "rise": return moving(0.55, 250, 3000, 0.8, 0.88) * 0.9 + sweep(90, 300, 0.55) * np.linspace(0, 1, int(0.55 * R)) ** 2 * 0.25
    if name == "lock": return add((0, key(0) * 1.1), (0.06, band(noise(0.06), 900, 3400) * dec(0.06, 0.012) * 0.8), (0.1, boom(95, 0.3, 0.06, 1)), (0.1, bell(1320, 0.5, 0.07) * 0.25))
    raise SystemExit("no sound " + name)

LEVEL = dict(key=.34, space=.36, tap=.42, tick=.22, ratchet=.42, pop=.34, ding=.34, chime=.3, sparkle=.3, whoosh=.36, swipe=.32, slide=.26, flick=.36, glide=.4, marker=.34, strike=.5, slam=.8, boom=.75, thud=.6, snap=.34, shuffle=.38, shutter=.4, switch=.4, toggle=.45, recon=.34, recoff=.3, suck=.42, unsuck=.42, stretch=.36, rise=.4, lock=.6)
DRY = {"boom", "slam", "thud", "key", "space", "tick"}
n = int((length + 0.5) * R); mix = np.zeros((n, 2)); wet = np.zeros((n, 2)); voice = np.zeros(n)
for i, e in enumerate(events["sounds"]):
    at = int(e["t"] * R)
    if e["name"] == "VOICE":
        w = wave.open(sys.argv[2]); v = np.frombuffer(w.readframes(w.getnframes()), "<i2").astype(float) / 32768; v = high(resample_poly(v, R, w.getframerate()), 90); v *= 0.16 / np.sqrt((v[np.abs(v) > 0.02] ** 2).mean()); voice[at:at + len(v)] += v[:n - at]; continue
    if e["name"] == "SAY":
        w = wave.open(sys.argv[4]); w.setpos(round(e["at"] * R)); v = np.frombuffer(w.readframes(round(e["d"] * R)), "<i2").astype(float) / 32768; v = high(v, 70) * 1.1; voice[at:at + len(v)] += v[:n - at]; continue
    x = make(e["name"], e.get("n", 0), e.get("d", 0.5)); x = x / np.abs(x).max() * LEVEL[e["name"]] * e["gain"]; x = x[:n - at]; tail = min(96, len(x)); x[-tail:] *= np.linspace(1, 0, tail)
    p = 0.0 if e["name"] in {"boom", "slam", "thud", "ding"} else 0.45 * np.sin(i * 2.39); l, r = np.cos((p + 1) * np.pi / 4), np.sin((p + 1) * np.pi / 4)
    s = np.stack([x * l, x * r], 1) * 1.414; mix[at:at + len(x)] += s; wet[at:at + len(x)] += s * (0.06 if e["name"] in DRY else 0.2)
# one small room for everything
ir = np.stack([high(noise(0.55), 250) * np.exp(-T(0.55) / 0.11) for _ in range(2)], 1); ir /= np.sqrt((ir ** 2).sum(0))
room = np.stack([fftconvolve(wet[:, c], ir[:, c])[:n] for c in range(2)], 1)
env = low(np.abs(voice), 6); duck = 1 - 0.55 * np.clip(env / 0.05, 0, 1)
out = (mix + room) * duck[:, None] + voice[:, None] * 1.05
out = np.tanh(out * 1.25) / np.tanh(1.25) * 0.89; out[-int(0.3 * R):] *= np.linspace(1, 0, int(0.3 * R))[:, None]; out = out[:int(length * R)]
w = wave.open(sys.argv[3], "wb"); w.setnchannels(2); w.setsampwidth(2); w.setframerate(R); w.writeframes((np.clip(out, -1, 1) * 32767).astype("<i2").tobytes()); w.close()
print(f"{len(events['sounds'])} sounds, peak {np.abs(out).max():.2f}, rms {np.sqrt((out ** 2).mean()):.3f}")
