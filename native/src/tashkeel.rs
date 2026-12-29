//! Adds tashkeel to Arabic text: the network of libtashkeel (Musharraf Omer, MIT, see tashkeel/LICENSE), run by hand
//! so the app needs no ONNX runtime. Trained mostly on formal Arabic; not for the Quran.

use std::sync::OnceLock;

const D: usize = 56;
const HEADS: usize = 8;
const MARKS: [&str; 16] = [
    "", "", "\u{64b}", "\u{64c}", "\u{64d}", "\u{64e}", "\u{64f}", "\u{650}", "\u{651}\u{64b}", "\u{651}\u{64c}",
    "\u{651}\u{64d}", "\u{651}\u{64e}", "\u{651}\u{64f}", "\u{651}\u{650}", "\u{652}", "\u{651}",
];
const CHARS: &str = "_ #!\"()-./:[]«»،؛؟ءآأؤإئابةتثجحخدذرزسشصضطظعغفقكلمنهوىي";
/// Attention is quadratic: longer text goes in pieces, cut at a sentence or a space.
const PIECE: usize = 400;

struct Dense { w: Vec<f32>, b: Vec<f32>, to: usize }
struct Norm { w: Vec<f32>, b: Vec<f32> }
struct Conv { w: Vec<f32>, b: Vec<f32>, k: usize }
struct Ffm { norm: Norm, up: Dense, down: Dense }
struct Gru { h: usize, input: usize, w: Vec<f32>, r: Vec<f32>, b: Vec<f32> }
struct Layer {
    ffm1: Ffm, attn_norm: Norm, q: Dense, k: Dense, v: Dense, o: Dense, ccm_norm: Norm,
    gru1: Gru, gru2: Gru, gru3: Gru, scale: Vec<f32>, shift: Vec<f32>, ffm2: Ffm, post: Norm,
}
struct Net {
    chars: Vec<f32>, hints: Vec<f32>, hint_scale: f32, pos_scale: f32, dense: Vec<Dense>, conv: Vec<Conv>,
    layers: Vec<Layer>, norm: Norm, out: Dense,
}

fn half(b: [u8; 2]) -> f32 {
    let h = u16::from_le_bytes(b) as u32;
    let (sign, exp, frac) = ((h & 0x8000) << 16, (h >> 10) & 31, h & 1023);
    if exp == 0 {
        let v = frac as f32 / 16_777_216.0;
        return if sign != 0 { -v } else { v };
    }
    f32::from_bits(sign | ((exp + 112) << 23) | (frac << 13))
}

struct Reader(std::slice::ChunksExact<'static, u8>);
impl Reader {
    fn take(&mut self, n: usize) -> Vec<f32> { (&mut self.0).take(n).map(|b| half([b[0], b[1]])).collect() }
    /// ONNX keeps weights as [from][to]; here each output has its row.
    fn dense(&mut self, from: usize, to: usize, bias: bool) -> Dense {
        let m = self.take(from * to);
        let mut w = vec![0.0; from * to];
        for i in 0..from { for j in 0..to { w[j * from + i] = m[i * to + j]; } }
        Dense { w, b: if bias { self.take(to) } else { vec![0.0; to] }, to }
    }
    fn norm(&mut self, n: usize) -> Norm { Norm { w: self.take(n), b: self.take(n) } }
    fn ffm(&mut self) -> Ffm { Ffm { norm: self.norm(D), up: self.dense(D, 4 * D, true), down: self.dense(4 * D, D, true) } }
    fn gru(&mut self, input: usize, h: usize) -> Gru {
        Gru { h, input, w: self.take(2 * 3 * h * input), r: self.take(2 * 3 * h * h), b: self.take(2 * 6 * h) }
    }
    fn layer(&mut self) -> Layer {
        let (ffm1, attn_norm) = (self.ffm(), self.norm(D));
        let (q, k, v, o) = (self.dense(D, D, false), self.dense(D, D, false), self.dense(D, D, false), self.dense(D, D, false));
        let ccm_norm = self.norm(D);
        // each GRU gives twice what the next one takes: a gate halves it
        let (gru1, gru2, gru3) = (self.gru(D, 2 * D), self.gru(D, 2 * D), self.gru(2 * D, D));
        let (gamma, beta, mean, var) = (self.take(2 * D), self.take(2 * D), self.take(2 * D), self.take(2 * D));
        let scale: Vec<f32> = gamma.iter().zip(&var).map(|(g, v)| g / (v + 1e-5).sqrt()).collect();
        let shift = (0..2 * D).map(|i| beta[i] - mean[i] * scale[i]).collect();
        Layer { ffm1, attn_norm, q, k, v, o, ccm_norm, gru1, gru2, gru3, scale, shift, ffm2: self.ffm(), post: self.norm(D) }
    }
}

fn net() -> &'static Net {
    static NET: OnceLock<Net> = OnceLock::new();
    NET.get_or_init(|| {
        let mut r = Reader(include_bytes!("../tashkeel/model.f16").chunks_exact(2));
        let n = Net {
            chars: r.take(54 * D), hints: r.take(16 * D), hint_scale: r.take(1)[0], pos_scale: r.take(1)[0],
            dense: vec![r.dense(D, 256, true), r.dense(256, 128, true), r.dense(128, D, true)],
            conv: [1, 3, 5, 7].map(|k| Conv { w: r.take(D * D * k), b: r.take(D), k }).into(),
            layers: vec![r.layer(), r.layer(), r.layer()], norm: r.norm(D), out: r.dense(D, 15, true),
        };
        assert_eq!(r.0.len(), 0);
        n
    })
}

#[inline]
fn dot(a: &[f32], b: &[f32]) -> f32 {
    let mut s = [0.0f32; 8];
    let (x, y) = (a.chunks_exact(8), b.chunks_exact(8));
    let rest: f32 = x.remainder().iter().zip(y.remainder()).map(|(a, b)| a * b).sum();
    for (p, q) in x.zip(y) { for i in 0..8 { s[i] += p[i] * q[i]; } }
    s.iter().sum::<f32>() + rest
}
fn sigmoid(x: f32) -> f32 { 1.0 / (1.0 + (-x).exp()) }

impl Dense {
    fn run(&self, x: &[f32]) -> Vec<f32> {
        let from = self.w.len() / self.to;
        x.chunks_exact(from).flat_map(|r| (0..self.to).map(move |j| dot(&self.w[j * from..(j + 1) * from], r) + self.b[j])).collect()
    }
}
impl Norm {
    fn run(&self, x: &[f32]) -> Vec<f32> {
        let n = self.w.len();
        x.chunks_exact(n).flat_map(|r| {
            let mean = r.iter().sum::<f32>() / n as f32;
            let dev = (r.iter().map(|v| (v - mean) * (v - mean)).sum::<f32>() / n as f32 + 1e-5).sqrt();
            (0..n).map(move |i| (r[i] - mean) / dev * self.w[i] + self.b[i])
        }).collect()
    }
}
impl Conv {
    fn run(&self, x: &[f32]) -> Vec<f32> {
        let len = x.len() / D;
        let mut y = Vec::with_capacity(x.len());
        for t in 0..len as isize { for o in 0..D {
            let mut s = self.b[o];
            for k in 0..self.k {
                let at = t + k as isize - (self.k / 2) as isize;
                if at < 0 || at >= len as isize { continue; }
                let row = &x[at as usize * D..][..D];
                for (i, v) in row.iter().enumerate() { s += v * self.w[(o * D + i) * self.k + k]; }
            }
            y.push(s);
        } }
        y
    }
}
impl Ffm {
    fn run(&self, x: &[f32]) -> Vec<f32> {
        let mut h = self.up.run(&self.norm.run(x));
        h.iter_mut().for_each(|v| *v *= sigmoid(*v));
        self.down.run(&h)
    }
}
impl Gru {
    /// Both directions, added, through tanh.
    fn run(&self, x: &[f32]) -> Vec<f32> {
        let (h, n) = (self.h, self.input);
        let len = x.len() / n;
        let mut y = vec![0.0; len * h];
        for dir in 0..2 {
            let w = &self.w[dir * 3 * h * n..];
            let r = &self.r[dir * 3 * h * h..];
            let b = &self.b[dir * 6 * h..];
            let mut state = vec![0.0f32; h];
            for step in 0..len {
                let t = if dir == 0 { step } else { len - 1 - step };
                let row = &x[t * n..][..n];
                // ONNX order: update, reset, hidden; the reset gate works after the recurrence
                let gate = |g: usize, i: usize| {
                    let j = g * h + i;
                    (dot(&w[j * n..][..n], row) + b[j], dot(&r[j * h..][..h], &state) + b[3 * h + j])
                };
                let next: Vec<f32> = (0..h).map(|i| {
                    let (z, r, c) = (gate(0, i), gate(1, i), gate(2, i));
                    let (z, r) = (sigmoid(z.0 + z.1), sigmoid(r.0 + r.1));
                    (1.0 - z) * (c.0 + r * c.1).tanh() + z * state[i]
                }).collect();
                state = next;
                for i in 0..h { y[t * h + i] += state[i]; }
            }
        }
        y.iter_mut().for_each(|v| *v = v.tanh());
        y
    }
}
fn add(x: &mut [f32], y: &[f32], by: f32) { x.iter_mut().zip(y).for_each(|(a, b)| *a += b * by); }

impl Layer {
    fn attention(&self, x: &[f32], pos: &[f32]) -> Vec<f32> {
        const N: usize = D / HEADS;
        let mut x = self.attn_norm.run(x);
        add(&mut x, pos, 1.0);
        let (q, k, v) = (self.q.run(&x), self.k.run(&x), self.v.run(&x));
        let len = x.len() / D;
        let mut y = vec![0.0; x.len()];
        let mut score = vec![0.0f32; len];
        for t in 0..len { for h in 0..HEADS {
            let a = &q[t * D + h * N..][..N];
            for (s, out) in score.iter_mut().enumerate() { *out = dot(a, &k[s * D + h * N..][..N]) / (N as f32).sqrt(); }
            let top = score.iter().copied().fold(f32::MIN, f32::max);
            score.iter_mut().for_each(|s| *s = (*s - top).exp());
            let sum: f32 = score.iter().sum();
            for (s, p) in score.iter().enumerate() { for i in 0..N { y[t * D + h * N + i] += p / sum * v[s * D + h * N + i]; } }
        } }
        self.o.run(&y)
    }

    fn run(&self, x: &[f32], pos: &[f32]) -> Vec<f32> {
        let mut x = x.to_vec();
        let y = self.ffm1.run(&x);
        add(&mut x, &y, 0.5);
        let y = self.attention(&x, pos);
        add(&mut x, &y, 1.0);
        let h = self.gru1.run(&self.ccm_norm.run(&x));
        let gated: Vec<f32> = h.chunks_exact(2 * D).flat_map(|r| (0..D).map(move |i| r[i] * sigmoid(r[D + i]))).collect();
        let mut h = self.gru2.run(&gated);
        for r in h.chunks_exact_mut(2 * D) { for i in 0..2 * D { let v = r[i] * self.scale[i] + self.shift[i]; r[i] = v * sigmoid(v); } }
        let y = self.gru3.run(&h);
        add(&mut x, &y, 1.0);
        let y = self.ffm2.run(&x);
        add(&mut x, &y, 0.5);
        let mut x = self.post.run(&x);
        x.iter_mut().for_each(|v| *v = v.tanh());
        x
    }
}

fn predict(chars: &[usize], hints: &[usize]) -> Vec<usize> {
    let n = net();
    let mut x: Vec<f32> = Vec::with_capacity(chars.len() * D);
    for (&c, &h) in chars.iter().zip(hints) { for i in 0..D { x.push(16.0 * (n.chars[c * D + i] + n.hint_scale * n.hints[h * D + i])); } }
    for d in &n.dense { x = d.run(&x); }
    for c in &n.conv { x = c.run(&x); }
    let mut pos = Vec::with_capacity(x.len());
    for t in 0..chars.len() {
        let angle = |j: usize| t as f32 * 10000f32.powf(-(j as f32) / 28.0);
        pos.extend((0..28).map(|j| angle(j).sin() * n.pos_scale));
        pos.extend((0..28).map(|j| angle(j).cos() * n.pos_scale));
    }
    let first = x.clone();
    for l in &n.layers { x = l.run(&x, &pos); }
    add(&mut x, &first, 1.0);
    n.out.run(&n.norm.run(&x)).chunks_exact(15).map(|r| (0..15).fold(0, |b, i| if r[i] > r[b] { i } else { b })).collect()
}

fn is_mark(c: char) -> bool { ('\u{64b}'..='\u{652}').contains(&c) }
fn takes_marks(c: char) -> bool { ('ء'..='ي').contains(&c) && c != 'ـ' }

/// [text] with its marks. Marks that are there already stay, and everything that isn't Arabic is left alone.
pub fn add_marks(text: &str) -> String {
    let mut out = String::with_capacity(text.len() * 2);
    let mut rest: Vec<char> = text.chars().collect();
    while !rest.is_empty() {
        let mut cut = rest.len();
        if let Some(line) = rest.iter().position(|&c| c == '\n') { cut = line + 1; }
        if cut > PIECE {
            let ends = |set: &str| rest[..PIECE].iter().rposition(|&c| set.contains(c)).filter(|&i| i > PIECE / 4);
            cut = ends(".!؟?").or_else(|| ends("،؛,")).or_else(|| ends(" ")).map_or(PIECE, |i| i + 1);
        }
        let tail = rest.split_off(cut);
        piece(&rest, &mut out);
        rest = tail;
    }
    out
}

fn piece(text: &[char], out: &mut String) {
    if !text.iter().any(|&c| takes_marks(c)) { return out.extend(text); }
    // (letter, its marks, where it is in the network's input)
    let mut letters: Vec<(char, String, Option<usize>)> = Vec::new();
    let (mut ids, mut hints) = (Vec::new(), Vec::new());
    for &c in text {
        if is_mark(c) { match letters.last_mut() { Some(l) => { l.1.push(c); continue } None => { out.push(c); continue } } }
        let known = if c.is_ascii_digit() || ('٠'..='٩').contains(&c) { '#' } else { c };
        let id = CHARS.chars().position(|k| k == known).filter(|&i| i > 0);
        if let Some(i) = id { ids.push(i); hints.push(1); }
        letters.push((c, String::new(), id.map(|_| ids.len() - 1)));
    }
    for l in &letters {
        let Some(at) = l.2 else { continue };
        let mut m = l.1.clone();
        if m.ends_with('\u{651}') && m.chars().count() == 2 { m = m.chars().rev().collect(); }
        hints[at] = MARKS.iter().rposition(|k| *k == m).filter(|&i| !m.is_empty() && i > 1).unwrap_or(1);
    }
    let marks = predict(&ids, &hints);
    for (c, own, at) in letters {
        out.push(c);
        if !own.is_empty() { out.push_str(&own) } else if let (Some(at), true) = (at, takes_marks(c)) { out.push_str(MARKS[marks[at]]) }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn marks_words() {
        // the shadda is written before the vowel on it, as people type it
        assert_eq!(add_marks("بسم الله الرحمن الرحيم").replace("\u{651}\u{64e}", "\u{64e}\u{651}"), "ب\u{650}س\u{652}م\u{650} الل\u{64e}\u{651}ه\u{650} الر\u{64e}\u{651}ح\u{652}م\u{64e}ن\u{650} الر\u{64e}\u{651}ح\u{650}يم");
    }

    #[test]
    fn leaves_the_rest_alone() {
        for t in ["", "hello, world 5!", "\n\n", "\u{64e}", "a\nb"] { assert_eq!(add_marks(t), t); }
        let out = add_marks("كتبَ الولد 12 درس in English 😀\nثم نام");
        assert_eq!(out.chars().filter(|c| !is_mark(*c)).collect::<String>(), "كتب الولد 12 درس in English 😀\nثم نام");
        assert!(out.starts_with("كَتَبَ"), "{out}");
    }

    #[test]
    fn long_text_keeps_every_letter() {
        let t = "ذهب الطالب إلى المدرسة في الصباح، وقرأ الدرس مع أصدقائه. ".repeat(30);
        let start = std::time::Instant::now();
        let out = add_marks(&t);
        println!("{} letters: {:?}", t.chars().count(), start.elapsed());
        assert_eq!(out.chars().filter(|c| !is_mark(*c)).collect::<String>(), t);
    }

    /// Against the original model: TASHKEEL_CHECK names a file of "id id..|hint hint..|answer answer.." lines.
    #[test]
    fn same_as_the_original() {
        let Ok(f) = std::env::var("TASHKEEL_CHECK") else { return };
        let nums = |s: &str| s.split(' ').map(|n| n.parse().unwrap()).collect::<Vec<usize>>();
        let (mut same, mut all) = (0, 0);
        for l in std::fs::read_to_string(f).unwrap().lines() {
            let p: Vec<_> = l.split('|').map(nums).collect();
            let got = predict(&p[0], &p[1]);
            all += got.len();
            same += got.iter().zip(&p[2]).filter(|(a, b)| a == b).count();
        }
        println!("same as the original: {same} of {all}");
        assert!(all > 0 && same * 1000 >= all * 998);
    }
}
