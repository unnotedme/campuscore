import { defineConfig, devices } from "@playwright/test";

/**
 * End-to-end and accessibility tests. They need the backend on :8080 with the demo data
 * (see README); Vite is started automatically. Locally you can use an installed Chrome
 * instead of downloading Playwright's browser:  PW_CHANNEL=chrome npx playwright test
 * To test a stack that is already running (such as docker compose), set its address:
 * E2E_BASE_URL=http://localhost:8081
 */
const external = process.env.E2E_BASE_URL;
const channel = process.env.PW_CHANNEL;
export default defineConfig({
  testDir: "./e2e",
  timeout: 30_000,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [["list"], ["html", { open: "never" }]] : "list",
  use: { baseURL: external ?? "http://localhost:5173", trace: "retain-on-failure" },
  webServer: external ? undefined : { command: "npm run dev", url: "http://localhost:5173", reuseExistingServer: true, timeout: 60_000 },
  projects: [
    { name: "desktop", use: { ...devices["Desktop Chrome"], viewport: { width: 1280, height: 800 }, ...(channel ? { channel } : {}) }, testIgnore: /responsive/ },
    { name: "phone", use: { ...devices["Pixel 7"], ...(channel ? { channel } : {}) }, testMatch: /responsive/ },
  ],
});
