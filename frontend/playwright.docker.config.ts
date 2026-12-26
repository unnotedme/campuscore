import { defineConfig, devices } from "@playwright/test";

/**
 * Tests for what only the Docker stack has: nginx, the uploads volume, e-mail, S3 and single sign-on.
 * They change data and recreate the backend container, so run them against a throwaway stack (see README).
 * COMPOSE_FILE must name the same files the stack was started with; docker compose reads it too.
 */
const channel = process.env.PW_CHANNEL;
export default defineConfig({
  testDir: "./e2e-docker",
  timeout: 90_000,
  workers: 1,
  retries: 0,
  reporter: process.env.CI ? [["list"], ["html", { open: "never" }]] : "list",
  use: {
    ...devices["Desktop Chrome"], ...(channel ? { channel } : {}),
    baseURL: `http://localhost:${process.env.WEB_PORT ?? 8081}`, trace: "retain-on-failure",
  },
});
