import { expect, test } from "@playwright/test";
import { open, signIn } from "./helpers";

test("the demo sign-in buttons work and land on the dashboard", async ({ page }) => {
  await page.goto("/login");
  await page.getByRole("button", { name: "Advisor" }).click();
  await expect(page.getByRole("heading", { level: 1 })).toHaveText(/Welcome, Dr\. Linda Wong/);
  await expect(page.getByRole("link", { name: "My advisees" })).toBeVisible();
});

test("a student sees requirement groups in the degree audit", async ({ page }) => {
  await signIn(page, "ana");
  await open(page, "/degree");
  await expect(page.getByRole("heading", { name: /B\.S\. Computer Science/ })).toBeVisible();
  await expect(page.getByRole("progressbar", { name: "Units earned toward the degree" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Computer science core" })).toBeVisible();
  await expect(page.getByText("SUBMITTED")).toBeVisible();
});

test("the schedule builder finds David a clash-free timetable", async ({ page }) => {
  await signIn(page, "david");
  await open(page, "/schedule-builder");
  await page.getByRole("checkbox", { name: /CS301/ }).check();
  await page.getByRole("checkbox", { name: /BUS510/ }).check();
  await page.getByRole("button", { name: "Build timetables" }).click();
  await expect(page.getByRole("heading", { name: /1 best option/ })).toBeVisible();
  await expect(page.getByText("CS301-01")).toBeVisible();
  await expect(page.getByRole("button", { name: "Enroll in option 1" })).toBeVisible();
});

test("the offline assistant streams an answer with a one-click action", async ({ page }) => {
  await signIn(page, "david");
  await open(page, "/assistant");
  await page.getByRole("textbox", { name: "Ask the assistant" }).fill("Build me a timetable for CS301 and BUS510");
  await page.getByRole("button", { name: "Send" }).click();
  await expect(page.getByRole("group", { name: "Suggested actions" }).last().getByRole("button", { name: /Enroll in CS301-01, BUS510-01/ })).toBeVisible();
});

test("a professor's gradebook shows weighted standing", async ({ page }) => {
  await signIn(page, "mchen");
  await open(page, "/classes/4");
  await page.getByRole("tab", { name: "Gradebook" }).click();
  const table = page.getByRole("table", { name: "Gradebook" });
  await expect(table.getByRole("columnheader", { name: "Homework" })).toBeVisible();
  await expect(table.getByRole("row", { name: /Ana Lopez/ })).toBeVisible();
});

test("the registrar's audit log shows who changed what", async ({ page }) => {
  await signIn(page, "admin");
  await open(page, "/admin/audit");
  await expect(page.getByRole("table", { name: "Audit entries" }).getByRole("row").nth(1)).toBeVisible();
});

test("anyone can check a document code", async ({ page }) => {
  await page.goto("/verify/NOPE-NOPE");
  await expect(page.getByRole("alert")).toHaveText(/No document was issued with that code/);
});

test("the sign-in page has no language picker; it follows the browser's saved choice", async ({ page }) => {
  await page.goto("/login");
  await expect(page.getByRole("combobox", { name: "Language" })).toHaveCount(0);
});

test("the language is set in Account settings, translates the menu and sets the page language", async ({ page }) => {
  await signIn(page, "ben");
  await open(page, "/account");
  try {
    await page.getByRole("combobox", { name: "Language used in CampusCore" }).selectOption("es");
    await expect(page.getByRole("heading", { level: 1 })).toHaveText("Configuración de la cuenta");
    await expect(page.getByRole("link", { name: "Inicio" })).toBeVisible();
    await expect(page.locator("html")).toHaveAttribute("lang", "es");
  } finally {
    await page.getByRole("combobox").first().selectOption("en");   // leave Ben's account in English
    await expect(page.getByRole("heading", { level: 1 })).toHaveText("Account settings");
  }
});

test("a user can upload and remove a profile picture", async ({ page }) => {
  await signIn(page, "pnair");
  await open(page, "/account");
  const png = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==", "base64");
  await page.locator("#avatar-file").setInputFiles({ name: "me.png", mimeType: "image/png", buffer: png });
  await expect(page.getByRole("status").getByText("Profile picture saved.")).toBeVisible();
  await expect(page.getByRole("img", { name: "Your profile picture" })).toBeVisible();
  await expect(page.locator("header img.avatar")).toBeVisible();     // the top bar shows it too
  await page.getByRole("button", { name: "Remove picture" }).click();
  await expect(page.getByRole("status").getByText("Profile picture removed.")).toBeVisible();
  await expect(page.getByRole("button", { name: "Upload a picture" })).toBeVisible();
});
