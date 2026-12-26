import { randomBytes } from "node:crypto";
import { expect, test } from "@playwright/test";
import { compose, docker, token, uploadDocument } from "./helpers";

test("the site and the backend's live updates work through nginx", async ({ page, request }) => {
  const socket = page.waitForEvent("websocket", (w) => w.url().includes("/ws"));
  await page.goto("/login");
  await page.getByRole("button", { name: "Student", exact: true }).click();
  await expect(page.getByRole("heading", { level: 1 })).toHaveText(/Welcome, Ana/);
  const ws = await socket;
  await expect.poll(() => page.evaluate(() => document.readyState)).toBe("complete");
  await page.waitForTimeout(1500);                                  // let the socket finish signing in
  const push = ws.waitForEvent("framereceived", (f) => String(f.payload).includes("Live check"));
  const res = await request.post("/api/sections/4/assignments", {
    headers: await token(request, "mchen"),
    data: { title: "Live check", type: "HOMEWORK", dueAt: new Date(Date.now() + 864e6).toISOString(), maxPoints: 10 },
  });
  expect(res.status()).toBe(201);
  await push;
});

test("password reset e-mail arrives and links to the site", async ({ request, baseURL }) => {
  await request.post("/api/auth/forgot-password", { data: { email: "chloe@campuscore.edu" } });
  const mailpit = `http://localhost:${process.env.MAILPIT_PORT ?? 8025}/api/v1`;
  const find = async () => (await (await request.get(`${mailpit}/messages`)).json()).messages
    .find((m: { To: { Address: string }[]; Subject: string }) => m.To[0].Address === "chloe@campuscore.edu" && /password/i.test(m.Subject));
  await expect.poll(find).toBeTruthy();
  const mail = await (await request.get(`${mailpit}/message/${(await find()).ID}`)).json();
  expect(mail.Text).toContain(`${baseURL}/reset-password`);
});

test("uploads survive a new backend container, and nginx finds it at its new address", async ({ request }) => {
  const bytes = randomBytes(300_000);
  const id = await uploadDocument(request, await token(request, "mchen"), bytes);
  const address = () => docker("inspect", "-f", "{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}", compose("ps", "-q", "backend"));
  const network = docker("inspect", "-f", "{{range $name, $_ := .NetworkSettings.Networks}}{{$name}}{{end}}", compose("ps", "-q", "backend"));
  const before = address();
  // Something else takes the freed address, so the new container must get another one.
  compose("rm", "-sf", "backend");
  const holder = docker("run", "-d", "--rm", "--network", network, "postgres:16-alpine", "sleep", "300");
  try {
    compose("up", "-d", "--no-deps", "backend");
    expect(address(), "the test needs a changed address").not.toBe(before);
    await expect.poll(async () => (await request.get("/api/auth/sso")).status(), { timeout: 60_000 }).toBe(200);
    const file = await request.get(`/api/materials/${id}/download`, { headers: await token(request, "ana") });
    expect(file.status()).toBe(200);
    expect((await file.body()).equals(bytes)).toBe(true);
  } finally {
    docker("rm", "-fv", holder);
  }
});
