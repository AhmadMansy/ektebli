//! Ektebli's bridge to tinyasr. `Live` (dictation) and `Recording` (files) turn word events into plain text;
//! `android` exposes them to Kotlin.

#[cfg(target_os = "android")]
mod android;
pub mod tashkeel;

use std::collections::VecDeque;
use std::sync::Arc;
use tinyasr::{Event, Models, Options, Session, Transcription, Word};

/// Appends words with the spacing the model asks for. Line-break words ("\n", "\n\n") get no spaces around them.
pub fn append_words(out: &mut String, words: &[Word], after_text: bool) {
    let mut glue = !after_text;
    for w in words {
        let brk = w.text.starts_with('\n');
        if !(glue || w.join || brk) {
            out.push(' ');
        }
        out.push_str(&w.text);
        glue = w.text.ends_with('\n');
    }
}

/// # Safety
/// The result must be dropped before the `Arc` it was made from (declare it first in the struct that holds both).
unsafe fn extend(models: &Arc<Models>) -> &'static Models {
    unsafe { &*Arc::as_ptr(models) }
}

/// What changed after a push.
#[derive(Debug, Default, PartialEq)]
pub struct Update {
    /// Final text to append (with its leading space when it needs one).
    pub commit: String,
    /// Text that may still change; replaces the previous one.
    pub partial: String,
    /// At the end of a long dictation: the whole text again, split into paragraphs.
    pub replace: Option<String>,
}

pub struct Live {
    session: Session<'static>, // before `_models`: dropped first
    _models: Arc<Models>,
    has_text: bool,
    partial: String,
}

impl Live {
    pub fn new(models: &Arc<Models>, lang: &str, low_cpu: bool) -> Result<Live, String> {
        let options = Options { low_cpu, ..Default::default() };
        let session = Session::new(unsafe { extend(models) }, lang, options)?;
        Ok(Live { session, _models: models.clone(), has_text: false, partial: String::new() })
    }

    pub fn push(&mut self, pcm: &[f32]) -> Option<Update> {
        let events = self.session.push(pcm);
        self.apply(events)
    }

    pub fn finish(&mut self) -> Update {
        let events = self.session.finish();
        let mut u = self.apply(events).unwrap_or_default();
        u.partial.clear();
        u
    }

    fn apply(&mut self, events: Vec<Event>) -> Option<Update> {
        let mut u = Update::default();
        let mut changed = false;
        for e in events {
            match e {
                Event::Commit(words) if !words.is_empty() => {
                    append_words(&mut u.commit, &words, self.has_text);
                    self.has_text = true;
                    self.partial.clear();
                    changed = true;
                }
                Event::Partial { open, tail } => {
                    self.partial.clear();
                    append_words(&mut self.partial, &open, self.has_text);
                    append_words(&mut self.partial, &tail, self.has_text || !open.is_empty());
                    changed = true;
                }
                Event::Replace(words) => {
                    let mut all = String::new();
                    append_words(&mut all, &words, false);
                    u.replace = Some(all);
                    changed = true;
                }
                _ => {}
            }
        }
        u.partial.push_str(&self.partial);
        changed.then_some(u)
    }
}

#[derive(Debug, PartialEq)]
pub struct Piece {
    pub start: f32,
    pub end: f32,
    pub text: String,
}

pub struct Recording {
    inner: Transcription<'static>, // before `_models`: dropped first
    _models: Arc<Models>,
    has_text: bool,
    ready: VecDeque<Vec<Word>>,
}

/// Cuts words into pieces short enough for a subtitle: after punctuation once a line is full, else at two lines.
fn cues(words: Vec<Word>) -> Vec<Vec<Word>> {
    const LINE: usize = 42;
    let mut out: Vec<Vec<Word>> = Vec::new();
    let mut len = 0;
    let mut full = true;
    for w in words {
        let n = w.text.chars().count();
        if full || len + n > 2 * LINE {
            out.push(Vec::new());
            len = 0;
        }
        len += n + 1;
        let end = w.text.ends_with(['.', '?', '!', '؟', '؛', '…']);
        full = (end && len > LINE / 2) || (len > LINE && w.text.ends_with(['،', ',', ':']));
        out.last_mut().unwrap().push(w);
    }
    out
}

impl Recording {
    pub fn new(models: &Arc<Models>, lang: &str) -> Result<Recording, String> {
        let inner = Transcription::new(unsafe { extend(models) }, lang, 0)?;
        Ok(Recording { inner, _models: models.clone(), has_text: false, ready: VecDeque::new() })
    }

    pub fn push(&mut self, pcm: &[f32]) {
        self.inner.push(pcm);
    }

    pub fn finish(&mut self) {
        self.inner.finish();
    }

    /// The next decoded piece, or None when more audio is needed (after `finish`: when all is done).
    pub fn next_piece(&mut self) -> Option<Piece> {
        loop {
            let Some(words) = self.ready.pop_front() else {
                self.ready.extend(cues(self.inner.next()?));
                continue;
            };
            let spoken = || words.iter().filter(|w| !w.text.trim().is_empty());
            let (Some(first), Some(last)) = (spoken().next(), spoken().next_back()) else {
                // only a line break: goes in front of the next words
                if let Some(next) = self.ready.front_mut() {
                    next.splice(0..0, words);
                }
                continue;
            };
            let (start, end) = (first.start, last.end);
            let mut text = String::new();
            append_words(&mut text, &words, self.has_text);
            self.has_text = true;
            return Some(Piece { start, end, text });
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn w(text: &str, join: bool) -> Word {
        Word { text: text.into(), start: 0.0, end: 0.0, join }
    }

    #[test]
    fn spacing() {
        let mut s = String::new();
        append_words(&mut s, &[w("Hello,", false), w("world.", false)], false);
        append_words(&mut s, &[w("\n\n", true), w("Next", false), w("字", true)], true);
        append_words(&mut s, &[w("end", false)], true);
        assert_eq!(s, "Hello, world.\n\nNext字 end");
    }

    #[test]
    fn subtitle_pieces() {
        let text = "Yes. A first sentence that is long enough. Then a second one, which goes on and on, with commas in it, \
                    and then one that never seems to stop for any kind of breath at all until the very end";
        let words: Vec<Word> = text.split_whitespace().map(|t| w(t, false)).collect();
        let c = cues(words.clone());
        assert_eq!(c.concat(), words, "nothing lost");
        let line = |c: &Vec<Word>| c.iter().map(|w| w.text.as_str()).collect::<Vec<_>>().join(" ");
        assert_eq!(line(&c[0]), "Yes. A first sentence that is long enough.");
        assert!(c.len() >= 4 && c.iter().all(|c| line(c).chars().count() <= 85));
    }
}
