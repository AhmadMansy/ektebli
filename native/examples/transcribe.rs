//! Desktop check of the same code the app runs: `transcribe <models dir> <pack> <lang|auto> <live|file> <16k mono s16 raw>...`
use std::{sync::Arc, time::Instant};
use ektebli::{Live, Recording};

fn main() {
    let a: Vec<String> = std::env::args().skip(1).collect();
    let dir = std::path::Path::new(&a[0]);
    let vad = std::fs::read(dir.join("silero_vad.onnx")).unwrap();
    let mut m = tinyasr::Models::load_file(dir.join(format!("{}.tzf", a[1])), dir.join("silero_vad.onnx")).unwrap();
    m.set_para_file(Some(&dir.join("tinypar.tpar"))).unwrap();
    m.set_threads(4);
    let m = Arc::new(m);
    let mut lid = tinyasr::lid::Model::from_bytes(&std::fs::read(dir.join("tinylid.bin")).unwrap()).unwrap();
    lid.set_vad(&vad).unwrap();
    for f in &a[4..] {
        let pcm: Vec<f32> = std::fs::read(f).unwrap().chunks_exact(2).map(|b| i16::from_le_bytes([b[0], b[1]]) as f32 / 32768.0).collect();
        let found = lid.detect(&pcm[..pcm.len().min(960_000)], &["ar", "en", "es", "it", "pt"]);
        let lang = if a[2] == "auto" { found.clone().map_or("en".into(), |f| f.0) } else { a[2].clone() };
        let t = Instant::now();
        let mut text = String::new();
        if a[3] == "live" {
            let mut s = Live::new(&m, &lang, false).unwrap();
            for c in pcm.chunks(1600) {
                if let Some(u) = s.push(c) { text += &u.commit }
            }
            let u = s.finish();
            text += &u.commit;
            if let Some(r) = u.replace { text = r }
        } else {
            let mut r = Recording::new(&m, &lang).unwrap();
            for c in pcm.chunks(16000) {
                r.push(c);
                while let Some(p) = r.next_piece() { text += &p.text }
            }
            r.finish();
            while let Some(p) = r.next_piece() { text += &p.text }
        }
        let (audio, took) = (pcm.len() as f32 / 16000.0, t.elapsed().as_secs_f32());
        println!("## {f} | {audio:.1}s in {took:.2}s = {:.0}x | lid {found:?}\n{text}\n", audio / took);
    }
}
