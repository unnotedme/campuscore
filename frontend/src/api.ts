// Minimal typed client for the CampusCore REST API.

export type Role = "STUDENT" | "PROFESSOR" | "ADVISOR" | "ADMIN";
export type Lang = "en" | "es";
export interface User { id: number; email: string; fullName: string; role: Role; department?: string; studentId?: number; language?: Lang;
  /** When the profile picture last changed; absent when there is none. */
  avatarUpdatedAt?: string }
export interface Violation { rule: string; message: string }

export class ApiError extends Error {
  constructor(public status: number, public code: string, message: string, public violations: Violation[] = []) {
    super(message);
  }
}

const TOKEN_KEY = "campuscore.token";
export const tokenStore = {
  get: () => localStorage.getItem(TOKEN_KEY),
  set: (t: string) => localStorage.setItem(TOKEN_KEY, t),
  clear: () => localStorage.removeItem(TOKEN_KEY),
};

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = {};
  const token = tokenStore.get();
  if (token) headers.Authorization = `Bearer ${token}`;
  let payload: BodyInit | undefined;
  if (body instanceof FormData) payload = body;
  else if (body !== undefined) {
    headers["Content-Type"] = "application/json";
    payload = JSON.stringify(body);
  }
  const res = await fetch(`/api${path}`, { method, headers, body: payload });
  if (res.status === 401 && token) {
    tokenStore.clear();
    window.location.assign("/login");
  }
  if (!res.ok) {
    let err: { code?: string; message?: string; violations?: Violation[] } = {};
    try { err = await res.json(); } catch { /* not JSON */ }
    throw new ApiError(res.status, err.code ?? String(res.status), err.message ?? res.statusText, err.violations ?? []);
  }
  if (res.status === 204) return undefined as T;
  const type = res.headers.get("Content-Type") ?? "";
  return (type.includes("json") ? res.json() : res.text()) as Promise<T>;
}

/**
 * POST that reads a Server-Sent Events reply (AI-06). Calls onEvent for every event as it arrives.
 * EventSource cannot send a body or headers, so the stream is parsed from fetch().
 */
async function stream(path: string, body: unknown, onEvent: (name: string, data: unknown) => void) {
  const res = await fetch(`/api${path}`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Accept: "text/event-stream", Authorization: `Bearer ${tokenStore.get()}` },
    body: JSON.stringify(body),
  });
  if (!res.ok || !res.body) {
    let err: { code?: string; message?: string } = {};
    try { err = await res.json(); } catch { /* not JSON */ }
    throw new ApiError(res.status, err.code ?? String(res.status), err.message ?? res.statusText);
  }
  const reader = res.body.pipeThrough(new TextDecoderStream()).getReader();
  let buffer = "";
  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += value;
    let cut;
    while ((cut = buffer.search(/\r?\n\r?\n/)) >= 0) {
      const raw = buffer.slice(0, cut);
      buffer = buffer.slice(cut).replace(/^\r?\n\r?\n/, "");
      let name = "message"; const data: string[] = [];
      for (const line of raw.split(/\r?\n/)) {
        if (line.startsWith("event:")) name = line.slice(6).trim();
        else if (line.startsWith("data:")) data.push(line.slice(5).replace(/^ /, ""));
      }
      if (!data.length) continue;
      const text = data.join("\n");
      let parsed: unknown = text;
      try { parsed = JSON.parse(text); } catch { /* plain text */ }
      onEvent(name, parsed);
    }
  }
}

export const api = {
  stream,
  patch: <T,>(p: string, b: unknown) => request<T>("PATCH", p, b),
  get: <T,>(p: string) => request<T>("GET", p),
  post: <T,>(p: string, b?: unknown) => request<T>("POST", p, b ?? {}),
  put: <T,>(p: string, b: unknown) => request<T>("PUT", p, b),
  del: <T,>(p: string) => request<T>("DELETE", p),
  /** Downloads a protected file by fetching it with the token, then saving it. */
  async download(path: string, fallbackName: string) {
    const res = await fetch(`/api${path}`, { headers: { Authorization: `Bearer ${tokenStore.get()}` } });
    if (!res.ok) throw new ApiError(res.status, "DOWNLOAD_FAILED", "Download failed");
    const name = /filename="?([^"]+)"?/.exec(res.headers.get("Content-Disposition") ?? "")?.[1] ?? fallbackName;
    const url = URL.createObjectURL(await res.blob());
    const a = Object.assign(document.createElement("a"), { href: url, download: name });
    a.click();
    URL.revokeObjectURL(url);
  },
};

// ---- shared DTOs
export interface Term { id: number; code: string; name: string; startDate: string; endDate: string; enrollmentOpen: string; enrollmentClose: string; dropDeadline: string; enrollmentOpenNow: boolean; current: boolean }
export interface Section { id: number; courseId: number; courseCode: string; courseTitle: string; department: string; units: number; termId: number; termCode: string; sectionCode: string; label: string; instructorId?: number; instructorName?: string; meetingDays?: string; startTime?: string; endTime?: string; room?: string; capacity: number; waitlistCapacity: number; status: string; enrolled: number; waitlisted: number }
export interface Enrollment { id: number; studentId: number; studentName: string; studentNumber: string; sectionId: number; sectionLabel: string; courseTitle: string; units: number; termId: number; termCode: string; termName: string; status: "ENROLLED" | "WAITLISTED" | "DROPPED" | "COMPLETED"; waitlistPosition?: number; grade?: string; meetingDays?: string; startTime?: string; endTime?: string; room?: string; instructorName?: string }
export interface Submission { id: number; assignmentId: number; studentId: number; studentName: string; studentNumber: string; content?: string; fileName?: string; submittedAt: string; late: boolean; score?: number; feedback?: string; gradedAt?: string }
export interface Assignment { id: number; sectionId: number; sectionLabel: string; courseTitle: string; title: string; description?: string; type: string; dueAt: string; maxPoints: number; mySubmission?: Submission; submissionCount?: number; ungradedCount?: number }
export interface Material { id: number; title: string; description?: string; fileName?: string; sizeBytes?: number; uploadedAt: string }
export interface Notification { id: number; type: string; title: string; body?: string; link?: string; readAt?: string; createdAt: string }
export interface Student { id: number; studentNumber: string; userId: number; fullName: string; email: string; dateOfBirth?: string; phone?: string; address?: string; programId?: number; programCode?: string; programName?: string; status: string; admittedOn?: string; gpa?: number; unitsEarned?: number }
export interface Program { id: number; code: string; name: string; degreeLevel: string; requiredUnits: number; active: boolean }
export interface Course { id: number; code: string; title: string; description?: string; department: string; units: number; active: boolean; prerequisites: { courseId: number; code: string; title: string; minGrade: string }[] }

// ---- formatting helpers
export const fmtDateTime = (iso: string) =>
  new Date(iso).toLocaleString(undefined, { weekday: "short", day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" });
export const fmtDate = (iso: string) =>
  new Date(iso.length === 10 ? iso + "T00:00:00" : iso).toLocaleDateString(undefined, { day: "numeric", month: "short", year: "numeric" });
export const fmtTime = (t?: string) => (t ? t.slice(0, 5) : "");
export const schedule = (s: { meetingDays?: string; startTime?: string; endTime?: string }) =>
  s.meetingDays ? `${s.meetingDays} ${fmtTime(s.startTime)}–${fmtTime(s.endTime)}` : "TBA";

export function relativeDue(iso: string): string {
  const ms = new Date(iso).getTime() - Date.now();
  const h = Math.round(ms / 3_600_000);
  if (h < 0) return h > -24 ? `${-h}h overdue` : `${Math.round(-h / 24)}d overdue`;
  if (h < 24) return `in ${h}h`;
  return `in ${Math.round(h / 24)}d`;
}

export const money = (n?: number | null) =>
  n == null ? "—" : n.toLocaleString(undefined, { style: "currency", currency: "USD" });

// ---- DTOs for advising, records and operations
export interface AuditCourse { courseId: number; code: string; title: string; units: number; progress: "DONE" | "IN_PROGRESS" | "PLANNED" | "MISSING"; grade?: string; termCode?: string; note?: string }
export interface Requirement { id: number; name: string; description?: string; minCourses?: number; minUnits?: number; minGrade?: string; coursesDone: number; unitsDone: number; outcome: "COMPLETE" | "IN_PROGRESS" | "PLANNED" | "INCOMPLETE"; courses: AuditCourse[] }
export interface DegreeAudit { programCode: string; programName: string; requiredUnits: number; unitsEarned: number; unitsInProgress: number; unitsPlanned: number; gpa?: number; minGpa: number; gpaMet: boolean; percentComplete: number; eligibleToGraduate: boolean; requirements: Requirement[] }
export interface PlanItem { id: number; termId: number; termCode: string; termName: string; courseId: number; courseCode: string; courseTitle: string; units: number; warnings: string[] }
export interface PlanTerm { termId: number; termCode: string; termName: string; units: number; items: PlanItem[] }
export interface Plan { studentId: number; status: "DRAFT" | "SUBMITTED" | "APPROVED" | "RETURNED"; comment?: string; reviewedBy?: string; terms: PlanTerm[]; warnings: Violation[] }
export interface Hold { id: number; studentId: number; studentName: string; holdType: string; reason: string; blocksEnrollment: boolean; placedBy?: string; placedAt: string; releasedBy?: string; releasedAt?: string }
export interface OverrideReq { id: number; studentId: number; studentName: string; sectionId: number; section: string; overrideType: "CAPACITY" | "PREREQUISITE"; reason: string; status: string; requestedAt: string; decidedBy?: string; decisionNote?: string; expiresOn?: string }
export interface MyAppointment { termId: number; termCode: string; termName: string; opensAt: string; open: boolean; unitsEarned?: number }
export interface Advisee { studentId: number; studentNumber: string; fullName: string; email: string; programCode?: string; status: string; gpa?: number; unitsEarned?: number; activeHolds: number; planStatus?: string; advisorName?: string }
export interface AdvisingNote { id: number; body: string; visibleToStudent: boolean; author: string; createdAt: string }
export interface LedgerEntry { id: number; termCode?: string; kind: string; description: string; amount: number; dueDate?: string; createdAt: string; createdBy?: string }
export interface Account { studentId: number; studentName: string; balance: number; pastDue: number; nextDueDate?: string; entries: LedgerEntry[] }
export interface Suggestion { kind: "ENROLL" | "ADD_TO_PLAN"; label: string; reason?: string; termId?: number; courseId?: number; sectionIds?: number[] }
export interface CategoryScore { categoryId?: number; name: string; weight: number; earned: number; possible: number; percent?: number }
