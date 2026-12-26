import { randomBytes } from "node:crypto";
import { expect, test } from "@playwright/test";
import { compose, token, uploadDocument } from "./helpers";

/** Needs docker-compose.s3.yml. Lists the bucket with the AWS command line, not through the app. */
const objects = (prefix: string): string[] => JSON.parse(compose("run", "--rm", "-T", "--no-deps", "--entrypoint", "aws", "s3-init",
  "s3api", "list-objects-v2", "--bucket", "campuscore", "--prefix", prefix, "--query", "Contents[].Key || `[]`", "--output", "json"));

test("a document is stored in the bucket, reads back and is deleted with its record", async ({ request }) => {
  const professor = await token(request, "mchen");
  const before = objects("materials/");
  const bytes = randomBytes(6 * 1024 * 1024);
  const id = await uploadDocument(request, professor, bytes);
  expect(objects("materials/")).toHaveLength(before.length + 1);
  const file = await request.get(`/api/materials/${id}/download`, { headers: await token(request, "ana") });
  expect((await file.body()).equals(bytes)).toBe(true);
  expect((await request.get(`/api/materials/${id}/download`)).status()).toBe(401);
  expect((await request.delete(`/api/materials/${id}`, { headers: professor })).ok()).toBe(true);
  expect(objects("materials/")).toEqual(before);
});

test("resubmitting homework replaces the stored file", async ({ request }) => {
  const professor = await token(request, "mchen"), student = await token(request, "ana");
  const { id: assignment } = await (await request.post("/api/sections/4/assignments", {
    headers: professor, data: { title: "S3 check", type: "HOMEWORK", dueAt: new Date(Date.now() + 864e6).toISOString(), maxPoints: 10 },
  })).json();
  let submission = 0;
  for (const text of ["first", "second"]) {
    const res = await request.post(`/api/assignments/${assignment}/submissions`, {
      headers: student, multipart: { content: text, file: { name: "work.txt", mimeType: "text/plain", buffer: Buffer.from(text) } },
    });
    expect(res.ok()).toBe(true);
    submission = (await res.json()).id;
    expect(objects(`submissions/${assignment}/`), `after the ${text} upload`).toHaveLength(1);
  }
  expect(await (await request.get(`/api/submissions/${submission}/download`, { headers: professor })).text()).toBe("second");
});
