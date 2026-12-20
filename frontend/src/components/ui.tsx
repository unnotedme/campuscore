import { useLayoutEffect, useRef, type KeyboardEvent, type ReactNode } from "react";
import { ApiError } from "../api";

/** Text for screen readers only. */
export const SrOnly = ({ children }: { children: ReactNode }) => <span className="sr-only">{children}</span>;

/** Errors are announced immediately (role="alert"). */
export function ErrorBox({ error }: { error: unknown }) {
  if (!error) return null;
  if (error instanceof ApiError && error.violations.length > 0) {
    return (
      <div className="alert bad" role="alert">
        <strong>{error.message}</strong>
        <ul>{error.violations.map((v, i) => <li key={i}><code>{v.rule}</code> {v.message}</li>)}</ul>
      </div>
    );
  }
  return <div className="alert bad" role="alert">{error instanceof Error ? error.message : String(error)}</div>;
}

/** Success / info messages are announced politely. The live region is always rendered so updates are picked up. */
export function Notice({ children, tone = "ok" }: { children?: ReactNode; tone?: "ok" | "info" }) {
  return <div role="status" aria-live="polite">{children ? <div className={`alert ${tone}`}>{children}</div> : null}</div>;
}

export const Empty = ({ children }: { children: ReactNode }) => <div className="empty">{children}</div>;

export const Loading = ({ label = "Loading…" }: { label?: string }) =>
  <div className="loading" role="status"><span className="spinner" aria-hidden="true" />{label}</div>;

const STATUS_TONE: Record<string, string> = {
  ENROLLED: "ok", ACTIVE: "ok", COMPLETED: "grey", WAITLISTED: "warn", PROBATION: "warn", ON_LEAVE: "warn",
  APPLICANT: "", DROPPED: "grey", SUSPENDED: "bad", WITHDRAWN: "grey", GRADUATED: "ok", OPEN: "ok",
  CLOSED: "grey", CANCELLED: "bad", REJECT: "bad", ENROLL: "ok", WAITLIST: "warn",
};
const BADGE_LABEL: Record<string, string> = { ENROLL: "Can enroll", WAITLIST: "Would be waitlisted", REJECT: "Not eligible" };
export const Badge = ({ value, tone }: { value: string; tone?: string }) =>
  <span className={`badge ${tone ?? STATUS_TONE[value] ?? ""}`}>{BADGE_LABEL[value] ?? value.replace(/_/g, " ")}</span>;

/** Visual seat bar. The numbers are always shown next to it, so the bar itself is hidden from assistive tech. */
export function SeatBar({ used, capacity }: { used: number; capacity: number }) {
  const pct = Math.min(100, Math.round((100 * used) / Math.max(1, capacity)));
  return (
    <span className="seats">
      <span className={`bar ${pct >= 100 ? "full" : ""}`} aria-hidden="true"><span style={{ width: `${pct}%` }} /></span>
      <span className="small">{used}/{capacity}<SrOnly> seats taken</SrOnly></span>
    </span>
  );
}

/**
 * Accessible table wrapper: caption for screen readers, th scope, a data-label on every cell so the
 * table can collapse into stacked cards on phones, and keyboard-scrollable when it overflows.
 */
export function DataTable({ label, children, stack = true, showCaption = false }:
  { label: string; children: ReactNode; stack?: boolean; showCaption?: boolean }) {
  const wrap = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    const w = wrap.current; const t = w?.querySelector("table"); if (!w || !t) return;
    // Columns whose header is screen-reader-only (e.g. "Actions") get no visible label when stacked.
    const heads = [...t.querySelectorAll("thead th")].map((th) => {
      th.setAttribute("scope", "col");
      const hidden = th.querySelector(".sr-only");
      return hidden && hidden.textContent === th.textContent ? "" : th.textContent?.trim() ?? "";
    });
    t.querySelectorAll("tbody tr").forEach((tr) => {
      let col = 0;
      [...tr.children].forEach((cell) => {
        const label = heads[col];
        if (label) cell.setAttribute("data-label", label); else cell.removeAttribute("data-label");
        col += (cell as HTMLTableCellElement).colSpan || 1;
      });
    });
    const scrollable = () => {
      if (w.scrollWidth > w.clientWidth + 1) w.setAttribute("tabindex", "0"); else w.removeAttribute("tabindex");
    };
    scrollable();
    const ro = new ResizeObserver(scrollable); ro.observe(w);
    return () => ro.disconnect();
  });
  return (
    <div className="table-wrap" ref={wrap} role="region" aria-label={label}>
      <table className={stack ? "stack-table" : undefined}>
        <caption className={showCaption ? "caption" : "sr-only"}>{label}</caption>
        {children}
      </table>
    </div>
  );
}

/** WAI-ARIA tabs with arrow-key navigation (automatic activation). */
export function Tabs({ id, label, tabs, value, onChange }:
  { id: string; label: string; tabs: { id: string; label: string }[]; value: string; onChange: (v: string) => void }) {
  const list = useRef<HTMLDivElement>(null);
  const onKey = (e: KeyboardEvent) => {
    const i = tabs.findIndex((t) => t.id === value);
    const next = e.key === "ArrowRight" ? (i + 1) % tabs.length : e.key === "ArrowLeft" ? (i - 1 + tabs.length) % tabs.length
      : e.key === "Home" ? 0 : e.key === "End" ? tabs.length - 1 : -1;
    if (next < 0) return;
    e.preventDefault();
    onChange(tabs[next].id);
    list.current?.querySelectorAll<HTMLButtonElement>("[role=tab]")[next]?.focus();
  };
  return (
    <div className="tabs" role="tablist" aria-label={label} ref={list} onKeyDown={onKey}>
      {tabs.map((t) => (
        <button key={t.id} type="button" role="tab" id={`${id}-tab-${t.id}`} aria-controls={`${id}-panel`}
          aria-selected={value === t.id} tabIndex={value === t.id ? 0 : -1} onClick={() => onChange(t.id)}>{t.label}</button>))}
    </div>
  );
}
export const TabPanel = ({ id, value, children }: { id: string; value: string; children: ReactNode }) =>
  <div role="tabpanel" id={`${id}-panel`} aria-labelledby={`${id}-tab-${value}`}>{children}</div>;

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

/** Page heading block. Every page has exactly one h1. */
export function PageHead({ title, subtitle, actions }: { title: ReactNode; subtitle?: ReactNode; actions?: ReactNode }) {
  return (
    <div className="pagehead">
      <div className="pagehead-text"><h1>{title}</h1>{subtitle && <div className="muted subtitle">{subtitle}</div>}</div>
      {actions && <div className="pagehead-actions">{actions}</div>}
    </div>
  );
}
