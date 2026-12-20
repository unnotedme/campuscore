import AxeBuilder from "@axe-core/playwright";
import { expect, type Page } from "@playwright/test";

/** Signs in through the API and stores the token before the app loads (faster than the form). */
export async function signIn(page: Page, who: string) {
  const res = await page.request.post("/api/auth/login", { data: { email: `${who}@campuscore.edu`, password: "password123" } });
  expect(res.ok(), `sign-in as ${who}`).toBeTruthy();
  const { token } = await res.json();
  await page.addInitScript((t) => { localStorage.setItem("campuscore.token", t); localStorage.setItem("cc.lang", "en"); }, token);
}

/** WCAG 2.2 A/AA plus best practices; any violation fails the test with a readable list. */
export async function expectAccessible(page: Page, where: string) {
  const r = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa", "best-practice"]).analyze();
  const list = r.violations.map((v) => `${v.id}: ${v.help} (${v.nodes.map((n) => n.target.join(" ")).slice(0, 3).join(" | ")})`);
  expect(list, `axe violations on ${where}`).toEqual([]);
}

/** Opens a page and waits until it has its heading and nothing is loading. */
export async function open(page: Page, path: string) {
  await page.goto(path);
  await expect(page.locator("main h1").first()).toBeVisible();
  await expect(page.getByText("Loading…")).toHaveCount(0, { timeout: 10_000 });
}
