import { expect, test, type Page } from "@playwright/test";

/** Needs docker-compose.sso.yml; the accounts are in docker/keycloak/campuscore-realm.json. */
async function campusSignIn(page: Page, who: string) {
  await page.goto("/login");
  await page.getByRole("link", { name: "Sign in with your campus account" }).click();
  await expect(page).toHaveURL(/keycloak\.localhost/);
  await page.locator("#username").fill(who);
  await page.locator("#password").fill("password123");
  await page.locator("#kc-login").click();
}

for (const [who, name] of [["ana", "Ana"], ["mchen", "Dr. Maya Chen"]]) {
  test(`${who} signs in with a campus account`, async ({ page }) => {
    await campusSignIn(page, who);
    await expect(page.getByRole("heading", { level: 1 })).toHaveText(`Welcome, ${name}`);
  });
}

for (const [who, why] of [["visitor", "has no CampusCore account"], ["unverified", "claims David's e-mail without verifying it"]]) {
  test(`${who} is turned away: ${why}`, async ({ page }) => {
    await campusSignIn(page, who);
    await expect(page.getByRole("alert")).toHaveText(/not linked to CampusCore/);
  });
}

test("a sign-in the provider refuses shows a message", async ({ page }) => {
  await page.goto("/login/oauth2/code/campus?error=access_denied&state=x");
  await expect(page.getByRole("alert")).toHaveText(/did not finish/);
});
