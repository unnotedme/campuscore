import { execFileSync } from "node:child_process";
import { expect, type APIRequestContext } from "@playwright/test";

const ROOT = new URL("../..", import.meta.url);

export const docker = (...args: string[]) => execFileSync("docker", args, { cwd: ROOT, encoding: "utf8" }).trim();
export const compose = (...args: string[]) => docker("compose", ...args);

export async function token(request: APIRequestContext, who: string) {
  const res = await request.post("/api/auth/login", { data: { email: `${who}@campuscore.edu`, password: "password123" } });
  expect(res.ok(), `sign-in as ${who}`).toBeTruthy();
  return { Authorization: `Bearer ${(await res.json()).token}` };
}

/** Uploads a course document to CS201-01 (section 4) as its professor. */
export async function uploadDocument(request: APIRequestContext, headers: Record<string, string>, bytes: Buffer): Promise<number> {
  const res = await request.post("/api/sections/4/materials", {
    headers, multipart: { title: "Stack check", file: { name: "check.pdf", mimeType: "application/pdf", buffer: bytes } },
  });
  expect(res.ok(), `upload: ${res.status()}`).toBeTruthy();
  return (await res.json()).id;
}
