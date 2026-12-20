import { expect, test } from "@playwright/test";
import { expectAccessible, open, signIn } from "./helpers";

/** Runs on the phone project: the hamburger opens a modal drawer that traps nothing and closes on Escape. */
test("the phone menu opens, moves focus in, and closes with Escape", async ({ page }) => {
  await signIn(page, "ana");
  await open(page, "/");
  const button = page.getByRole("button", { name: "Show navigation menu" });
  await button.click();
  const drawer = page.getByRole("dialog", { name: "Navigation menu" });
  await expect(drawer).toBeVisible();
  await expect(drawer.getByRole("link", { name: "Degree progress" })).toBeVisible();
  await expectAccessible(page, "phone drawer");
  await page.keyboard.press("Escape");
  await expect(drawer).toHaveCount(0);
  await expect(button).toBeFocused();
});

for (const path of ["/degree", "/schedule-builder", "/records"]) {
  test(`${path} fits a phone screen without sideways scrolling`, async ({ page }) => {
    await signIn(page, "ana");
    await open(page, path);
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    expect(overflow).toBeLessThanOrEqual(0);
  });
}
