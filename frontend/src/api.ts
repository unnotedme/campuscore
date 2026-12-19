// Minimal typed client for the CampusCore REST API.

export type Role = "STUDENT" | "PROFESSOR" | "ADMIN";
export interface User { id: number; email: string; fullName: string; role: Role; department?: string; studentId?: number }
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

export const api = {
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
