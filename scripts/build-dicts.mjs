// Makes the keyboard's word lists and emoji list (android/app/src/main/assets/kb). The results are committed;
// run this only to change them. Words: FrequencyWords (OpenSubtitles 2018), CC BY-SA 4.0. Never-suggest list: LDNOOBW, CC BY 4.0.
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";

const WORDS =
  "https://raw.githubusercontent.com/hermitdave/FrequencyWords/525f9b560de45753a5ea01069454e72e9aa541c6/content/2018";
const RUDE =
  "https://raw.githubusercontent.com/LDNOOBW/List-of-Dirty-Naughty-Obscene-and-Otherwise-Bad-Words/master";
const EMOJI = "https://www.unicode.org/Public/emoji/16.0/emoji-test.txt";
const out = join(import.meta.dirname, "../android/app/src/main/assets/kb");
mkdirSync(out, { recursive: true });

const text = async (url) => {
  const r = await fetch(url);
  if (!r.ok) throw new Error(`${url}: HTTP ${r.status}`);
  return r.text();
};

const LETTERS = {
  ar: /^[ء-غف-ي]+$/,
  en: /^[a-z]+$/,
  es: /^[a-záéíóúüñ]+$/,
  it: /^[a-zàèéìíîòóùú]+$/,
  pt: /^[a-záâãàçéêíóôõúü]+(-[a-záâãàçéêíóôõúü]+)?$/,
};
// the list cuts "don't" into "don" + "'t"
const PIECES =
  "don didn doesn isn wasn couldn wouldn shouldn aren weren hasn haven hadn ain mustn needn ll ve re gonna's em dont cant wont didnt doesnt isnt wasnt couldnt wouldnt shouldnt arent werent hasnt havent hadnt im ive youre theyre thats whats youve theyve".split(
    " ",
  );
const SHORT = {
  6.6: "I'm don't it's that's you're",
  6.2: "can't I'll didn't he's what's I've let's we're there's she's they're isn't doesn't",
  5.7: "won't you'll I'd wasn't haven't you've we'll who's where's here's we've couldn't wouldn't aren't",
  5.2: "you'd he'll it'll they'll she'll shouldn't weren't hasn't they've he'd how's she'd we'd hadn't they'd ain't",
  4.2: "mustn't needn't that'll who'd when's why's everyone's someone's o'clock y'all",
};
// one or two letters: only real words, the subtitles are full of fragments
const TINY = {
  en: "a i ad ah am an as at be by do eh go ha he hi if in is it me mr ms my no of oh ok on or ox pa pm so to tv uh uk up us we",
  es: "a e o u y ah al da de di el en es fe fue ha he id ir la le lo me mi ni no oh os se si sé su sí te ti tu tú un va ve vi ya yo dé él",
  it: "a e è i o ad ah ai al ce ci da di do dà eh ed fa fu gli ha ho il in io la le li lo lì là ma me mi ne no né oh ok se si sì so sa su sù sta te ti tu tv un va vi",
  pt: "a e é o à ah ai ao aí as às da de do dá dê ei em eu fé foi há ir já la lá lo má me na no nó né oh ok os ou pá pé só se si sé te ti tu tv um uns vi vá vê",
};

for (const lang of Object.keys(LETTERS)) {
  const rude = new Set(
    (await text(`${RUDE}/${lang}`)).split(/\r?\n/).map((w) => w.trim().toLowerCase()),
  );
  const tiny = TINY[lang] && new Set(TINY[lang].split(" "));
  const found = new Map();
  let total = 0;
  for (const line of (
    await text(
      `${WORDS}/${lang === "pt" ? "pt_br" : lang}/${lang === "pt" ? "pt_br" : lang}_50k.txt`,
    )
  ).split("\n")) {
    const [w, n] = line.trim().split(" ");
    if (!w) continue;
    total += +n;
    const word = w.replace(/[\u064b-\u0652\u0670\u0640]/g, "");
    if (!LETTERS[lang].test(word) || word.length > 22) continue;
    if (tiny && word.length <= 2 && !tiny.has(word)) continue;
    if (lang === "ar" && word.length < 2) continue;
    if (lang === "en" && PIECES.includes(word)) continue;
    if (/(.)\1\1/.test(word)) continue; // "nooo"
    found.set(word, (found.get(word) ?? 0) + +n);
  }
  // Zipf scale: 3 = once in a million words, 6 = once in a thousand
  const scale = new Map([...found].map(([w, n]) => [w, Math.log10((n / total) * 1e9)]));
  if (lang === "en") {
    for (const [z, words] of Object.entries(SHORT))
      for (const w of words.split(" ")) scale.set(w, +z);
    scale.set("I", scale.get("i"));
    scale.delete("i");
  }
  // the subtitles are in standard Arabic; people type Egyptian
  if (lang === "ar")
    for (const w of readFileSync(join(import.meta.dirname, "egyptian.txt"), "utf8")
      .split(/\s+/)
      .filter(Boolean)) {
      const word = w.replace(/[\u064b-\u0652]/g, "");
      scale.set(word, Math.max(scale.get(word) ?? 0, 5.4));
    }
  const lines = [...scale]
    .sort((a, b) => b[1] - a[1])
    .slice(0, 45_000)
    .map(([w, z]) => `${w}\t${rude.has(w) ? 0 : Math.max(1, Math.round(z * 20))}`);
  writeFileSync(join(out, `${lang}.txt`), `${lines.join("\n")}\n`);
  console.log(lang, lines.length);
}

const groups = [];
for (const line of (await text(EMOJI)).split("\n")) {
  const g = line.match(/^# group: (.+)/);
  if (g) {
    if (g[1] !== "Component") groups.push([]);
    continue;
  }
  const m = line.match(/; fully-qualified\s+# (\S+) E/);
  if (m && !/[\u{1F3FB}-\u{1F3FF}]/u.test(m[1])) groups.at(-1).push(m[1]);
}
writeFileSync(join(out, "emoji.txt"), `${groups.map((g) => g.join(" ")).join("\n")}\n`);
console.log("emoji", groups.map((g) => g.length).join(" "));
