import { expect, test } from "@playwright/test";
import { expectAccessible, open, signIn } from "./helpers";

/** Every page, for every role, must pass axe with no violations. Tabs are opened too. */
const PAGES: Record<string, { path: string; tabs?: string[] }[]> = {
  ana: [{ path: "/" }, { path: "/enrollment" }, { path: "/classes" }, { path: "/classes/4", tabs: ["Documents", "Announcements", "My grade"] },
    { path: "/grades" }, { path: "/degree" }, { path: "/schedule-builder" }, { path: "/records", tabs: ["Permission requests", "Account", "Documents"] },
    { path: "/evaluations" }, { path: "/calendar" }, { path: "/messages" }, { path: "/notifications" }, { path: "/assistant" }, { path: "/profile" }, { path: "/account" }],
  mchen: [{ path: "/" }, { path: "/classes" }, { path: "/classes/4", tabs: ["Roster & grades", "Gradebook", "Attendance", "Announcements", "Evaluations"] }, { path: "/approvals" }],
  lwong: [{ path: "/" }, { path: "/advising" }, { path: "/advising/1", tabs: ["Notes", "Holds"] }],
  admin: [{ path: "/" }, { path: "/admin/students" }, { path: "/admin/catalog" }, { path: "/advising" }, { path: "/advising/5", tabs: ["Holds", "Account", "Advisor"] },
    { path: "/admin/finance" }, { path: "/admin/terms" }, { path: "/admin/reports" }, { path: "/admin/audit" }, { path: "/admin/settings" }, { path: "/approvals" }],
};

for (const [who, pages] of Object.entries(PAGES)) {
  test.describe(`${who}`, () => {
    test.beforeEach(async ({ page }) => { await signIn(page, who); });
    for (const p of pages) {
      test(`${p.path} is accessible`, async ({ page }) => {
        await open(page, p.path);
        await expectAccessible(page, p.path);
        for (const tab of p.tabs ?? []) {
          await page.getByRole("tab", { name: tab, exact: true }).click();
          await expect(page.getByRole("tab", { name: tab, exact: true })).toHaveAttribute("aria-selected", "true");
          await expect(page.getByText("Loading…")).toHaveCount(0, { timeout: 10_000 });
          await expectAccessible(page, `${p.path} → ${tab}`);
        }
      });
    }
  });
}

test.describe("signed out", () => {
  for (const path of ["/login", "/register", "/forgot-password", "/reset-password?token=x", "/verify"]) {
    test(`${path} is accessible`, async ({ page }) => {
      await page.goto(path);
      await expect(page.locator("h1")).toBeVisible();
      await expectAccessible(page, path);
    });
  }
});
