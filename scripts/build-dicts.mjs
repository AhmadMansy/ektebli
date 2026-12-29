// Makes the keyboard's word lists and emoji list (android/app/src/main/assets/kb). The results are committed;
// run this only to change them. Words: FrequencyWords (OpenSubtitles 2018), CC BY-SA 4.0. Never-suggest list: LDNOOBW, CC BY 4.0.
// Egyptian words, and which word follows which in Arabic and English: Egyptian Arabic-English Parallel Corpus by Mohamed
// Abdalkader, CC BY 4.0. Which word follows which in the others: Tatoeba, CC BY 2.0 FR. Emoji names: Unicode CLDR.
// Downloads are kept in the temp folder; unpacking Tatoeba's bz2 needs python.
import { execFileSync } from "node:child_process";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const WORDS =
  "https://raw.githubusercontent.com/hermitdave/FrequencyWords/525f9b560de45753a5ea01069454e72e9aa541c6/content/2018";
const RUDE =
  "https://raw.githubusercontent.com/LDNOOBW/List-of-Dirty-Naughty-Obscene-and-Otherwise-Bad-Words/master";
const EMOJI = "https://www.unicode.org/Public/emoji/16.0/emoji-test.txt";
const EGYPTIAN =
  "https://huggingface.co/datasets/Mo-Abdalkader/Egyptian-Arabic-English-Parallel-Corpus/resolve/0c820cb7f2c1f418177cb757156f8a6e1c2648b5/SFT/Train/merged/train.jsonl";
const TATOEBA = "https://downloads.tatoeba.org/exports/per_language";
const CLDR = "https://raw.githubusercontent.com/unicode-org/cldr-json/48.0.0/cldr-json";
const out = join(import.meta.dirname, "../android/app/src/main/assets/kb");
mkdirSync(out, { recursive: true });

const cache = join(tmpdir(), "ektebli-dicts");
mkdirSync(cache, { recursive: true });
const get = async (url) => {
  const file = join(cache, url.replace(/[^a-z0-9.]+/gi, "_").slice(-120));
  if (!existsSync(file)) {
    const r = await fetch(url);
    if (!r.ok) throw new Error(`${url}: HTTP ${r.status}`);
    writeFileSync(file, Buffer.from(await r.arrayBuffer()));
  }
  return file;
};
const text = async (url) => readFileSync(await get(url), "utf8");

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

/** Slips so common that the subtitles are full of them: as unknown words they are corrected. */
const SLIPS =
  "wierd adress wich untill realy recieve beleive definately seperate tommorow tommorrow tomorow occured goverment freind thier alot becuase becouse didnt doesnt couldnt wouldnt shouldnt wasnt isnt arent havent hasnt thats whats".split(
    " ",
  );

const plain = (s) => s.replace(/[\u064b-\u0652\u0670\u0640]/g, "");
/** As fold() in Words.kt, for Arabic. */
const fold = (s) =>
  plain(s)
    .replace(/[أإآٱ]/g, "ا")
    .replace(/ة/g, "ه")
    .replace(/[ىئ]/g, "ي")
    .replace(/ؤ/g, "و");

const sentences = { ar: [], en: [] };
for (const l of (await text(EGYPTIAN)).split("\n")) {
  if (!l) continue;
  const { input, output } = JSON.parse(l);
  sentences.ar.push(plain(input));
  sentences.en.push(output);
}
for (const [lang, code] of [
  ["en", "eng"],
  ["es", "spa"],
  ["it", "ita"],
  ["pt", "por"],
]) {
  const file = await get(`${TATOEBA}/${code}/${code}_sentences.tsv.bz2`);
  const tsv = execFileSync(
    "python",
    ["-c", "import bz2,sys;sys.stdout.buffer.write(bz2.open(sys.argv[1]).read())", file],
    { maxBuffer: 1 << 29, encoding: "utf8" },
  );
  sentences[lang] ??= [];
  for (const l of tsv.split("\n")) {
    const s = l.split("\t")[2];
    // the site's stock characters would be in every second suggestion
    if (s && !/\b(Tom|Mary|Maria|María|Boston|Sami|Layla|Ziri|Yanni|Skura|Mennad)\b/.test(s))
      sentences[lang].push(s);
  }
}

/** For the commonest words, the words that most often come next: "word TAB next next next". */
function pairs(lang, scale, rude) {
  const word = lang === "ar" ? /[ء-غف-ي]+|[^\sء-غف-ي]+/g : /[\p{L}'’]+|[^\s\p{L}'’]+/gu;
  const known = new Map([...scale.keys()].map((w) => [w.toLowerCase(), w]));
  const next = new Map();
  for (const s of sentences[lang]) {
    let before = "";
    for (const [m] of s.matchAll(word)) {
      const w = known.get(m.replace("’", "'").toLowerCase());
      if (before && w && !rude.has(w)) {
        const n = next.get(before) ?? next.set(before, new Map()).get(before);
        n.set(w, (n.get(w) ?? 0) + 1);
      }
      before = w ? (lang === "ar" ? fold(w) : w.toLowerCase()) : "";
    }
  }
  const lines = [...next]
    .map(([w, n]) => [w, [...n].reduce((a, [, c]) => a + c, 0), n])
    .sort((a, b) => b[1] - a[1])
    .slice(0, 12_000)
    .map(([w, , n]) => [
      w,
      [...n]
        .filter(([, c]) => c >= 3)
        .sort((a, b) => b[1] - a[1])
        .slice(0, 8)
        .map(([x]) => x),
    ])
    .filter(([, n]) => n.length);
  writeFileSync(
    join(out, `${lang}.next.txt`),
    `${lines.map(([w, n]) => `${w}\t${n.join(" ")}`).join("\n")}\n`,
  );
  console.log(lang, "next", lines.length);
}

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
  if (lang === "en") for (const w of SLIPS) scale.delete(w);
  // the subtitles are in standard Arabic; people type Egyptian
  if (lang === "ar") {
    const spoken = new Map();
    let all = 0;
    for (const s of sentences.ar)
      for (const [w] of s.matchAll(/[ء-غف-ي]+/g)) {
        all++;
        if (w.length > 1 && w.length <= 22 && !/(.)\1\1/.test(w))
          spoken.set(w, (spoken.get(w) ?? 0) + 1);
      }
    for (const w of new Set([...found.keys(), ...spoken.keys()])) {
      const n = spoken.get(w) ?? 0;
      if (n < 3 && !found.has(w)) continue;
      const share = (0.3 * (found.get(w) ?? 0)) / total + (0.7 * n) / all;
      scale.set(w, Math.log10(share * 1e9));
    }
    for (const w of readFileSync(join(import.meta.dirname, "egyptian.txt"), "utf8")
      .split(/\s+/)
      .filter(Boolean)) {
      const word = w.replace(/[\u064b-\u0652]/g, "");
      scale.set(word, Math.max(scale.get(word) ?? 0, 5.2));
    }
  }
  const lines = [...scale]
    .sort((a, b) => b[1] - a[1])
    .slice(0, lang === "ar" ? 60_000 : 45_000)
    .map(([w, z]) => `${w}\t${rude.has(w) ? 0 : Math.max(1, Math.round(z * 20))}`);
  writeFileSync(join(out, `${lang}.txt`), `${lines.join("\n")}\n`);
  console.log(lang, lines.length);
  pairs(lang, new Map([...scale].filter(([, z]) => z > 0)), rude);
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

// what each emoji is called and what it is about, for the search: "emoji TAB Arabic words TAB English words"
const names = {};
for (const lang of ["ar", "en"]) {
  names[lang] = {
    ...JSON.parse(await text(`${CLDR}/cldr-annotations-full/annotations/${lang}/annotations.json`))
      .annotations.annotations,
    ...JSON.parse(
      await text(
        `${CLDR}/cldr-annotations-derived-full/annotationsDerived/${lang}/annotations.json`,
      ),
    ).annotationsDerived.annotations,
  };
}
const words = (lang, e) => {
  const a = names[lang][e] ?? names[lang][e.replaceAll("\ufe0f", "")] ?? {};
  const all = [...(a.tts ?? []), ...(a.default ?? [])].join(" ").toLowerCase();
  return [...new Set((lang === "ar" ? fold(all) : all).match(/[\p{L}\p{N}]+/gu) ?? [])].join(" ");
};
const named = groups.flat().map((e) => `${e}\t${words("ar", e)}\t${words("en", e)}`);
writeFileSync(join(out, "emoji-names.txt"), `${named.join("\n")}\n`);
console.log("emoji names", named.filter((l) => /\t./.test(l)).length, "of", named.length);
