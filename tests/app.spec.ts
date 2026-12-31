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
  await page.getByRole("button", { name: "خيارات أخرى" }).click();
  await page.getByRole("button", { name: "حذف" }).click();
  await expect(page.locator(".note")).toHaveCount(3);
  await shot(page, "delete-ar");
  await page.getByRole("button", { name: "تراجع" }).click();
  await expect(page.locator(".note")).toHaveCount(4);
});

test("transcribe a file and share subtitles", async ({ page }) => {
  await open(page, "en");
  await page.getByRole("button", { name: "Transcribe a file" }).click();
  await shot(page, "pick-en");
  await page.getByRole("button", { name: "Choose files" }).click();
  await expect(page.locator("progress")).toBeVisible();
  await expect(page.locator(".paper textarea")).toHaveJSProperty("readOnly", true);
  await shot(page, "working-en");
  await expect(page.locator(".work")).toBeHidden({ timeout: 8000 });
  await expect(page.locator(".paper .meta").first()).toContainText("1:00العربية");
  await expect(page.locator(".paper textarea")).toHaveJSProperty("readOnly", false);
  await page.getByRole("button", { name: "Share" }).click();
  await expect(page.getByRole("button", { name: "Timed subtitles (SRT)" })).toBeVisible();
});

test("keyboard set-up follows the phone's state", async ({ page }) => {
  await open(page, "ar", "#/keyboard");
  await expect(page.locator(".steps .done")).toHaveCount(1);
  await shot(page, "keyboard-ar");
  await page.getByRole("button", { name: "فعّل" }).click();
  await page.getByRole("button", { name: "انتقل" }).click();
  await expect(page.locator(".steps .done")).toHaveCount(3);
});

test("copied texts can expire, and hidden words come back", async ({ page }) => {
  await open(page, "en", "#/keyboard");
  await page.getByRole("link", { name: "Copied and learned words" }).click();
  await page.getByRole("button", { name: "A day" }).click();
  await expect(page.getByRole("button", { name: "A day" })).toHaveAttribute("aria-pressed", "true");
  await page.getByRole("button", { name: "Suggest again: كلمه" }).click();
  await expect(page.getByText("Words never suggested")).toHaveCount(0);
  await page.getByRole("button", { name: "Back" }).click();
  await expect(page.getByRole("link", { name: "Copied and learned words" })).toContainText("A day");
  await page.getByRole("link", { name: "Suggestions" }).click();
  await expect(page.getByRole("checkbox", { name: /Voice commands/ })).toBeChecked();
});

test("keyboard options and shortcuts", async ({ page }) => {
  await open(page, "en", "#/keyboard/typing");
  await expect(page.getByLabel("Swipe typing")).toBeChecked();
  await shot(page, "keyboard-options-en");
  await page.goto("/#/keyboard/phrases");
  await page.getByLabel("Shortcut").fill("omw");
  await page.getByLabel("Full text").fill("On my way!");
  await page.locator("form").first().getByRole("button", { name: "Add" }).click();
  await expect(page.locator(".shortcuts").first()).toContainText("On my way!");
  await page.getByRole("button", { name: "Delete omw" }).click();
  await expect(page.locator(".shortcuts").first().locator("> div")).toHaveCount(0);
  await page.goto("/#/keyboard/look");
  await page.getByRole("button", { name: "Black" }).click();
  await expect(page.getByRole("button", { name: "Black" })).toHaveAttribute("aria-pressed", "true");
});

test("every Arabic layout can be chosen and shows its picture", async ({ page }) => {
  await open(page, "en", "#/keyboard/letters");
  await expect(page.getByRole("radio")).toHaveCount(14); // 12 Arabic, 2 Latin
  await expect(page.getByRole("radio", { name: "Ektebli Like" })).toBeChecked();
  const last = page.locator(".layout > div").last();
  for (const [name, start] of [
    ["Windows The same", "ئءؤر"],
    ["Classic phone", "ئءؤرذد"],
    ["iPhone Apple", "ءظطذ"],
    ["Wider keys The", "طثرذد"],
    ["Samsung and Google", "ذءؤر"],
    ["Invented", "ثخجح"],
    ["Sounds like English", "زخصذ"],
    ["AZERTY Windows", "ئءؤرﻻ"],
    ["Alphabetical", "ىةءي"],
    ["Big screen", "ئءؤرذى"],
    ["12 keys Like the old", "ن ه و ي"],
    ["Ektebli Like", "ئءؤردى"],
  ] as const) {
    await page.getByRole("radio", { name }).check();
    await expect(last).toContainText(start);
  }
  await shot(page, "keyboard-layouts-en");
  await page.getByRole("radio", { name: "12 keys abc" }).check();
  await expect(page.getByRole("radio", { name: "Ektebli Like" })).toBeChecked();
  await page.getByRole("radio", { name: "12 keys Like the old" }).check();
  await page.locator(".layout").scrollIntoViewIfNeeded();
  await shot(page, "keyboard-keypad-en");
});

test("settings: languages, theme, about", async ({ page }) => {
  await open(page, "en", "#/settings");
  await shot(page, "settings-en");
  await page.getByRole("radio", { name: "Dark" }).check();
  await expect(page.locator("html")).toHaveCSS("color-scheme", "dark");
  await expect(page.locator("html")).toHaveCSS("background-color", "rgb(14, 19, 32)");
  await shot(page, "settings-dark-en");
  await page.reload();
  await expect(page.locator("html")).toHaveCSS("color-scheme", "dark");
  await expect(page.locator("html")).toHaveCSS("background-color", "rgb(14, 19, 32)");
  await page.getByRole("radio", { name: "Automatic" }).check();
  await expect(page.locator("html")).toHaveCSS("color-scheme", "light dark");
  await page.getByRole("radio", { name: "العربية" }).check();
  await expect(page.locator("html")).toHaveAttribute("dir", "rtl");
  await shot(page, "settings-ar");
  await page.getByRole("link", { name: "الكلام والتسجيل" }).click();
  await page.getByLabel("English").click();
  await page.getByLabel("العربية").click();
  await expect(page.getByLabel("العربية")).toBeChecked();
  await page.goto("/#/settings/about");
  await expect(page.getByRole("link", { name: /سنابل آبس/ })).toHaveAttribute(
    "href",
    "https://sanabelapps.com/",
  );
  await expect(page.getByRole("link", { name: /مفتوح المصدر/ })).toContainText("Apache 2.0");
  await shot(page, "about-ar");
  await page.getByRole("link", { name: "نصوص الرخص" }).click();
  await expect(page.locator(".legal")).toContainText("Silero Team");
});

test("back climbs from any screen, and never returns to a finished recording", async ({ page }) => {
  await open(page, "en", "#/keyboard/look");
  const back = page.getByRole("button", { name: "Back" });
  await back.click();
  await expect(page).toHaveURL(/#\/keyboard$/);
  await back.click();
  await expect(page).toHaveURL(/#\/settings$/);
  await back.click();
  await expect(page.locator(".dock")).toBeVisible();
  await page.getByRole("button", { name: "Keyboard" }).click();
  await expect(back).toBeVisible();
  await back.click();
  await expect(page.locator(".dock")).toBeVisible(); // it was opened from here
  await page.getByRole("button", { name: "Record a note" }).click();
  await expect(page.locator("mark")).not.toBeEmpty();
  await page.getByRole("button", { name: "Done" }).click();
  await expect(page.locator(".paper")).toBeVisible();
  await back.click();
  await expect(page.locator(".dock")).toBeVisible();
});

test("pin, tag, continue by voice", async ({ page }) => {
  await open(page, "en");
  await page.locator(".note").last().click();
  await page.getByRole("button", { name: "Pin" }).click();
  await page.locator(".tags").getByRole("button", { name: "Tags" }).click();
  await page.getByLabel("New tag").fill("work");
  await shot(page, "tags-en");
  await page.getByRole("button", { name: "Done" }).click();
  await expect(page.locator(".tags")).toContainText("work");
  await page.getByRole("button", { name: "Continue by voice" }).click();
  await expect(page.locator(".live")).toContainText("Ideas for the talk");
  await expect(page.locator("mark")).toContainText("يتكتب لوحده", { timeout: 9000 });
  await page.getByRole("button", { name: "Done" }).click();
  await expect(page.locator(".paper textarea")).toHaveValue(/under ten\.\n\nفكرة/);
  await page.getByRole("button", { name: "Back" }).click();
  await expect(page.locator(".note").first()).toContainText("Ideas for the talk");
  await page.getByRole("button", { name: "work", exact: true }).click();
  await expect(page.locator(".note")).toHaveCount(1);
  await shot(page, "home-tags-en");
});

test("a written note stays only if something was written", async ({ page }) => {
  await open(page, "en");
  await page.getByRole("button", { name: "Write a note" }).click();
  await expect(page.locator(".paper textarea")).toBeVisible();
  await page.getByRole("button", { name: "Back" }).click();
  await expect(page.locator(".note")).toHaveCount(3);
  await page.getByRole("button", { name: "Write a note" }).click();
  await page.locator(".paper textarea").fill("milk");
  await page.getByRole("button", { name: "Back" }).click();
  await expect(page.locator(".note")).toHaveCount(4);
});

test("listen while the words follow", async ({ page }) => {
  await open(page, "ar", "#/note/2");
  await page.getByRole("button", { name: "تشغيل" }).click();
  await expect(page.locator(".lines .now")).toContainText("لا يذكر");
  await page.locator(".lines button").last().click();
  await expect(page.locator(".lines .now")).toContainText("وإنما");
  await shot(page, "listen-ar");
  await page.getByRole("button", { name: "إيقاف مؤقت" }).click();
  await expect(page.getByRole("button", { name: "تشغيل" })).toBeVisible();
});

test("arrange the bar, ready messages, own colours", async ({ page }) => {
  await open(page, "en", "#/keyboard/bar");
  const order = page.locator(".order label");
  await page.getByRole("button", { name: "Earlier: Voice" }).click();
  await expect(order.nth(3)).toContainText("Voice");
  await page.locator(".order").getByRole("checkbox", { name: "Text tools" }).check();
  await expect(order.nth(5)).toContainText("Text tools");
  await page.locator(".order").getByRole("checkbox", { name: "Undo" }).check();
  await expect(page.locator(".order").getByRole("checkbox", { name: "Language" })).toBeDisabled();
  await page.locator(".order").scrollIntoViewIfNeeded();
  await shot(page, "keyboard-tools-en");
  await page.goto("/#/keyboard/phrases");
  await page.getByLabel("Folder").fill("Work");
  await page.getByLabel("Message", { exact: true }).fill("Thank you for your patience.");
  await page.locator("form").last().getByRole("button", { name: "Add" }).click();
  await expect(page.locator(".shortcuts").nth(1)).toContainText("Thank you");
  await shot(page, "keyboard-phrases-en");
  await page.goto("/#/keyboard/look");
  await page.getByRole("button", { name: "My colours" }).click();
  await expect(page.locator("input[type=color]")).toHaveCount(2);
  await page.getByRole("button", { name: "Forest" }).click();
  await expect(page.getByRole("button", { name: "Forest" })).toHaveAttribute(
    "aria-pressed",
    "true",
  );
  await expect(page.locator("input[type=color]").first()).toHaveValue("#0b3d2e");
  await page.getByRole("button", { name: "Colourful" }).click();
  await expect(page.locator("input[type=color]")).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Forest" })).toHaveAttribute(
    "aria-pressed",
    "false",
  );
  await shot(page, "keyboard-look-en");
});

test("backup and names", async ({ page }) => {
  await open(page, "ar", "#/settings/speech");
  await page.getByLabel("أسماء وكلمات خاصة").fill("منصور\nسنابل");
  await shot(page, "speech-ar");
  await page.goto("/#/settings/backup");
  await page.getByRole("button", { name: "استعادة نسخة" }).click();
  await expect(page.locator(".toast")).toContainText("2");
  await shot(page, "backup-ar");
  await page.goto("/#/settings/speech");
  await expect(page.getByLabel("أسماء وكلمات خاصة")).toHaveValue("منصور\nسنابل");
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
    for (const hash of [
      "",
      "#/keyboard",
      "#/keyboard/letters",
      "#/keyboard/look",
      "#/keyboard/bar",
      "#/keyboard/phrases",
      "#/settings",
      "#/settings/about",
      "#/settings/licences",
      "#/transcribe",
      "#/note/2",
    ]) {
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
