import type { ReactNode } from "react";
import { ApiError } from "../api";

export function ErrorBox({ error }: { error: unknown }) {
  if (!error) return null;
  if (error instanceof ApiError && error.violations.length > 0) {
    return (
      <div className="alert bad">
        <strong>{error.message}</strong>
        <ul>{error.violations.map((v, i) => <li key={i}><code>{v.rule}</code> {v.message}</li>)}</ul>
      </div>
    );
  }
  return <div className="alert bad">{error instanceof Error ? error.message : String(error)}</div>;
}

export const Empty = ({ children }: { children: ReactNode }) => <div className="empty">{children}</div>;

const STATUS_TONE: Record<string, string> = {
  ENROLLED: "ok", ACTIVE: "ok", COMPLETED: "grey", WAITLISTED: "warn", PROBATION: "warn", ON_LEAVE: "warn",
  APPLICANT: "", DROPPED: "grey", SUSPENDED: "bad", WITHDRAWN: "grey", GRADUATED: "ok", OPEN: "ok",
  CLOSED: "grey", CANCELLED: "bad", REJECT: "bad", ENROLL: "ok", WAITLIST: "warn",
};
export const Badge = ({ value, tone }: { value: string; tone?: string }) =>
  <span className={`badge ${tone ?? STATUS_TONE[value] ?? ""}`}>{value.replace("_", " ")}</span>;

export function SeatBar({ used, capacity }: { used: number; capacity: number }) {
  const pct = Math.min(100, Math.round((100 * used) / capacity));
  return <div className={`bar ${pct >= 100 ? "full" : ""}`} title={`${used}/${capacity}`}><div style={{ width: `${pct}%` }} /></div>;
}

/** Tiny, safe markdown: **bold**, "- " bullets and paragraphs. Escapes everything else. */
export function Markdownish({ text }: { text: string }) {
  const blocks = text.split(/\n{2,}/);
  return (
    <div className="md">
      {blocks.map((b, i) => {
        const lines = b.split("\n");
        const bullets = lines.filter((l) => /^\s*[-*] /.test(l));
        const head = lines.filter((l) => !/^\s*[-*] /.test(l)).join(" ");
        return (
          <div key={i}>
            {head && <p>{inline(head)}</p>}
            {bullets.length > 0 && <ul>{bullets.map((l, j) => <li key={j}>{inline(l.replace(/^\s*[-*] /, ""))}</li>)}</ul>}
          </div>
        );
      })}
    </div>
  );
}
function inline(s: string) {
  return s.split(/(\*\*[^*]+\*\*)/g).map((part, i) =>
    part.startsWith("**") && part.endsWith("**") ? <strong key={i}>{part.slice(2, -2)}</strong> : <span key={i}>{part}</span>);
}
