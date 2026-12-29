import { beforeEach, expect, test, vi } from "vitest";

vi.stubGlobal("localStorage", { getItem: () => null, setItem: () => {} });
vi.stubGlobal("document", { documentElement: {} });
const { setLang, strings } = await import("../src/i18n");
const { direction, duration, heading, preview, when } = await import("../src/format");

const note = {
  id: "1",
  kind: "voice",
  title: "",
  lang: "ar",
  state: "DONE",
  created: 0,
  seconds: 0,
  pinned: false,
  tags: [] as string[],
} as const;

beforeEach(() => setLang("ar"));

test("duration", () => {
  expect(duration(5)).toBe("0:05");
  expect(duration(65.4)).toBe("1:05");
  expect(duration(36_061)).toBe("10:01:01");
});

test("heading falls back to the first words", () => {
  expect(heading({ ...note, title: "عنوان" })).toBe("عنوان");
  expect(heading({ ...note, preview: "أهلا يا صديقي." })).toBe("أهلا يا صديقي");
  expect(heading({ ...note, preview: "one two three four five six seven" })).toBe(
    "one two three four five six…",
  );
  expect(heading({ ...note, preview: " " })).toBe(strings.ar.untitled);
});

test("direction follows the text, then the language", () => {
  expect(direction("12. أهلا hello", "en")).toBe("rtl");
  expect(direction("hello أهلا", "ar")).toBe("ltr");
  expect(direction("", "ar")).toBe("rtl");
  expect(direction("123", "en")).toBe("ltr");
});

test("dates: time today, day otherwise, year when it is another", () => {
  const now = new Date(2026, 11, 28, 15).getTime();
  expect(when(new Date(2026, 11, 28, 9, 5).getTime(), now)).toContain("9:05");
  expect(when(new Date(2026, 10, 3).getTime(), now)).not.toContain("2026");
  expect(when(new Date(2025, 10, 3).getTime(), now)).toContain("2025");
});

test("the preview does not repeat the heading", () => {
  expect(preview({ ...note, preview: "one two three four five six seven" })).toBe("seven");
  expect(preview({ ...note, title: "T", preview: "one two" })).toBe("one two");
});
