import { expect, type Page, test } from "@playwright/test";

const open = async (page: Page, l = "ar", hash = "") => {
  await page.addInitScript((l) => localStorage.setItem("ui", l), l);
  await page.goto(`/${hash}`);
};
const shot = (page: Page, name: string) =>
  page.screenshot({ path: `test-results/shots/${name}.png` });

test("record a note, edit it, find it, delete it", async ({ page }) => {
  await open(page);
  await shot(page, "home-ar");
  await page.getByRole("button", { name: "سجّل ملاحظة" }).click();
  await expect(page.locator("mark")).toContainText("يتكتب لوحده", { timeout: 9000 });
  await shot(page, "record-ar");
  await page.getByRole("button", { name: "تم" }).click();
  await expect(page.locator(".paper textarea")).toHaveValue(/يتكتب لوحده/);
  await page.locator(".title").fill("فكرة");
  await shot(page, "note-ar");
  await page.getByRole("button", { name: "رجوع" }).click();
  await page.getByRole("searchbox").fill("فكرة");
  await expect(page.locator(".note")).toHaveCount(1);
  await page.locator(".note").click();
  await page.getByRole("button", { name: "حذف" }).click();
  await shot(page, "delete-ar");
  await page.locator(".danger").click();
  await expect(page.locator(".note")).toHaveCount(3);
});

test("transcribe a file and share subtitles", async ({ page }) => {
  await open(page, "en");
  await page.getByRole("button", { name: "Transcribe a file" }).click();
  await shot(page, "pick-en");
  await page.getByRole("button", { name: "Choose a file" }).click();
  await expect(page.locator("progress")).toBeVisible();
  await expect(page.locator(".paper textarea")).toHaveJSProperty("readOnly", true);
  await shot(page, "working-en");
  await expect(page.locator(".work")).toBeHidden({ timeout: 8000 });
  await expect(page.locator(".paper .meta")).toContainText("1:00 · العربية");
  await expect(page.locator(".paper textarea")).toHaveJSProperty("readOnly", false);
  await page.getByRole("button", { name: "Share" }).click();
  await expect(page.getByRole("button", { name: "Timed subtitles (SRT)" })).toBeVisible();
});

test("keyboard set-up follows the phone's state", async ({ page }) => {
  await open(page, "ar", "#/keyboard");
  await expect(page.locator(".steps .done")).toHaveCount(1);
  await shot(page, "keyboard-ar");
  await page.getByRole("button", { name: "فعّل" }).click();
  await page.getByRole("button", { name: "حوّل" }).click();
  await expect(page.locator(".steps .done")).toHaveCount(3);
});

test("copied texts can expire, and hidden words come back", async ({ page }) => {
  await open(page, "en", "#/keyboard");
  await page.getByRole("button", { name: "A day" }).click();
  await expect(page.getByRole("button", { name: "A day" })).toHaveAttribute("aria-pressed", "true");
  await page.getByRole("button", { name: "Suggest again: كلمه" }).click();
  await expect(page.getByText("Words never suggested")).toHaveCount(0);
  await expect(page.getByRole("checkbox", { name: /Voice commands/ })).toBeChecked();
});

test("keyboard options and shortcuts", async ({ page }) => {
  await open(page, "en", "#/keyboard");
  await expect(page.getByLabel("Swipe typing")).toBeChecked();
  await page.getByLabel("Shortcut").fill("omw");
  await page.getByLabel("Full text").fill("On my way!");
  await page.getByRole("button", { name: "Add" }).click();
  await expect(page.locator(".shortcuts").first()).toContainText("On my way!");
  await shot(page, "keyboard-options-en");
  await page.getByRole("button", { name: "Delete omw" }).click();
  await expect(page.locator(".shortcuts").first().locator("> div")).toHaveCount(0);
  await page.getByRole("button", { name: "Black" }).click();
  await expect(page.getByRole("button", { name: "Black" })).toHaveAttribute("aria-pressed", "true");
});

test("every Arabic layout can be chosen and shows its picture", async ({ page }) => {
  await open(page, "en", "#/keyboard");
  await expect(page.getByRole("radio")).toHaveCount(7);
  await expect(page.getByRole("radio", { name: "Ektebli Like" })).toBeChecked();
  const last = page.locator(".layout > div").last();
  for (const [name, start] of [
    ["Windows The same", "ئءؤر"],
    ["ASUS 2018 ZenUI", "ئءؤرذد"],
    ["ASUS 2018, tablet", "ئءؤرذى"],
    ["Wider keys The", "طثرذد"],
    ["Android", "ذءؤر"],
    ["Invented", "ثخجح"],
    ["Ektebli Like", "ئءؤردى"],
  ] as const) {
    await page.getByRole("radio", { name }).check();
    await expect(last).toContainText(start);
  }
  await shot(page, "keyboard-layouts-en");
});

test("settings: at least one language stays on", async ({ page }) => {
  await open(page, "en", "#/settings");
  await page.getByLabel("English").click();
  await page.getByLabel("العربية").click();
  await expect(page.getByLabel("العربية")).toBeChecked();
  await page.getByRole("button", { name: "العربية" }).click();
  await expect(page.locator("html")).toHaveAttribute("dir", "rtl");
  await shot(page, "settings-ar");
});

test("dark", async ({ page }) => {
  await page.emulateMedia({ colorScheme: "dark" });
  await open(page);
  await expect(page.locator(".note").first()).toBeVisible();
  await shot(page, "home-dark");
});

test("nothing is wider than a small phone", async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 600 });
  for (const l of ["ar", "en"])
    for (const hash of ["", "#/keyboard", "#/settings", "#/note/2"]) {
      await open(page, l, hash);
      await expect(page.locator("#app > *").first()).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(
        320,
      );
    }
});

test("the app follows the phone's language until one is chosen", async ({ browser }) => {
  for (const [locale, dir] of [
    ["en-US", "ltr"],
    ["ar-EG", "rtl"],
  ] as const) {
    const page = await (await browser.newContext({ locale })).newPage();
    await page.goto("/");
    await expect(page.locator("html")).toHaveAttribute("dir", dir);
    expect(await page.evaluate(() => localStorage.getItem("ui"))).toBeNull();
  }
});
