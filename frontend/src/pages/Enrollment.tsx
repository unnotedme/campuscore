import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api, fmtDate, schedule, type Enrollment, type Section, type Term, type Violation } from "../api";
import { useLoad } from "../hooks";
import { Badge, DataTable, Empty, ErrorBox, Loading, Notice, PageHead, SeatBar } from "../components/ui";

interface Check { outcome: "ENROLL" | "WAITLIST" | "REJECT"; violations: Violation[]; seatsAvailable: number; waitlistLength: number }

export default function EnrollmentPage() {
  const [terms] = useLoad(() => api.get<Term[]>("/catalog/terms"));
  const [termId, setTermId] = useState<number | null>(null);
  const [q, setQ] = useState("");
  const [query, setQuery] = useState("");
  const [sections, , reloadSections] = useLoad(
    () => (termId ? api.get<Section[]>(`/catalog/terms/${termId}/sections?q=${encodeURIComponent(query)}`) : Promise.resolve(null)), [termId, query]);
  const [seats, , reloadSeats] = useLoad(() => api.get<Enrollment[]>("/enrollments"));
  const [checks, setChecks] = useState<Record<number, Check>>({});
  const [error, setError] = useState<unknown>(null);
  const [flash, setFlash] = useState<string | null>(null);
  const [busy, setBusy] = useState<number | null>(null);

  useEffect(() => {
    if (terms && termId === null) setTermId((terms.find((t) => t.enrollmentOpenNow) ?? terms[0])?.id ?? null);
  }, [terms, termId]);
  // Debounce typing so results don't re-render on every keystroke.
  useEffect(() => { const t = setTimeout(() => setQuery(q), 250); return () => clearTimeout(t); }, [q]);

  const term = terms?.find((t) => t.id === termId);
  const mine = seats?.filter((s) => s.termId === termId && (s.status === "ENROLLED" || s.status === "WAITLISTED")) ?? [];
  const held = new Set(mine.map((s) => s.sectionId));
  const enrolledUnits = mine.filter((s) => s.status === "ENROLLED").reduce((a, s) => a + s.units, 0);
  const refresh = () => { reloadSections(); reloadSeats(); setChecks({}); };

  const check = async (s: Section) => {
    setError(null); setBusy(s.id);
    try {
      const c = await api.post<Check>("/enrollments/validate", { sectionId: s.id });
      setChecks({ ...checks, [s.id]: c });
      setFlash(`${s.label}: ${c.outcome === "ENROLL" ? "you can enroll" : c.outcome === "WAITLIST" ? "class is full, you would join the waitlist"
        : `not eligible (${c.violations.length} rule${c.violations.length === 1 ? "" : "s"})`}.`);
    } catch (e) { setError(e); }
    finally { setBusy(null); }
  };
  const enroll = async (id: number) => {
    setError(null); setFlash(null); setBusy(id);
    try {
      const e = await api.post<Enrollment>("/enrollments", { sectionId: id });
      setFlash(e.status === "WAITLISTED" ? `Added to the waitlist for ${e.sectionLabel} (#${e.waitlistPosition}).` : `Enrolled in ${e.sectionLabel}.`);
      refresh();
    } catch (e) { setError(e); }
    finally { setBusy(null); }
  };
  const drop = async (s: Enrollment) => {
    const late = term && new Date() > new Date(term.dropDeadline + "T23:59:59");
    if (!confirm(`Drop ${s.sectionLabel}?${late ? " The drop deadline has passed: a W grade will be recorded." : ""}`)) return;
    try { await api.del(`/enrollments/${s.id}`); setFlash(`Dropped ${s.sectionLabel}.`); refresh(); } catch (e) { setError(e); }
  };

  return (
    <>
      <PageHead title="Enrollment"
        subtitle={term && <>{term.name}: enrollment {fmtDate(term.enrollmentOpen)} – {fmtDate(term.enrollmentClose)} · drop deadline {fmtDate(term.dropDeadline)}{" "}
          <Badge value={term.enrollmentOpenNow ? "Enrollment open" : "Enrollment closed"} tone={term.enrollmentOpenNow ? "ok" : "grey"} /></>}
        actions={<label className="field-inline">Term
          <select value={termId ?? ""} onChange={(e) => setTermId(Number(e.target.value))}>
            {terms?.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
          </select></label>} />
      <Notice>{flash}</Notice>
      <ErrorBox error={error} />

      <section className="card" style={{ marginBottom: 16 }} aria-labelledby="sched-title">
        <div className="card-head"><h2 id="sched-title">My schedule</h2><span className="small muted">{enrolledUnits} enrolled units</span></div>
        {!seats ? <Loading /> : mine.length === 0 ? <Empty>No classes in this term yet. Search below to add one.</Empty> : (
          <DataTable label="My schedule for this term">
            <thead><tr><th>Class</th><th>Schedule</th><th className="num">Units</th><th>Status</th><th><span className="sr-only">Actions</span></th></tr></thead>
            <tbody>{mine.map((s) => (
              <tr key={s.id}><td><Link to={`/classes/${s.sectionId}`}>{s.sectionLabel}</Link><div className="small muted">{s.courseTitle}</div></td>
                <td className="small">{schedule(s)} · {s.room}</td>
                <td className="num">{s.units}</td><td><Badge value={s.status} />{s.waitlistPosition && <span className="small muted"> #{s.waitlistPosition}</span>}</td>
                <td><div className="cell-actions"><button className="danger small" onClick={() => drop(s)} aria-label={`Drop ${s.sectionLabel}`}>Drop</button></div></td></tr>))}
            </tbody>
          </DataTable>)}
      </section>

      <section className="card" aria-labelledby="search-title">
        <div className="card-head">
          <h2 id="search-title">Class search</h2>
          <label className="field-inline" style={{ flex: "1 1 240px", maxWidth: 340 }}><span className="sr-only">Search classes</span>
            <input type="search" placeholder="Search by course code, title or department" value={q} onChange={(e) => setQ(e.target.value)} /></label>
        </div>
        <p className="small muted" style={{ marginTop: 0 }}>Use <b>Check</b> to see whether you meet the rules before enrolling.</p>
        {!sections ? <Loading /> : sections.length === 0 ? <Empty>No classes match “{query}”.</Empty> : (
          <DataTable label="Classes offered this term">
            <thead><tr><th>Class</th><th>Instructor</th><th>Schedule</th><th>Seats</th><th><span className="sr-only">Actions</span></th></tr></thead>
            <tbody>{sections.map((s) => {
              const c = checks[s.id];
              return (
                <tr key={s.id}>
                  <td><b>{s.label}</b> {s.courseTitle}<div className="small muted">{s.department} · {s.units} units</div>
                    {c && <div style={{ marginTop: 6 }}><Badge value={c.outcome} />
                      {c.violations.length > 0 && <ul className="small" style={{ color: "var(--bad)", margin: "4px 0 0", paddingLeft: 18 }}>
                        {c.violations.map((v, i) => <li key={i}><code>{v.rule}</code> {v.message}</li>)}</ul>}
                      {c.outcome === "WAITLIST" && <div className="small muted">Class is full; you would be #{c.waitlistLength + 1} on the waitlist.</div>}</div>}
                  </td>
                  <td className="small">{s.instructorName ?? "TBA"}</td>
                  <td className="small">{schedule(s)}<div className="muted">{s.room}</div></td>
                  <td><SeatBar used={s.enrolled} capacity={s.capacity} />
                    {s.waitlisted > 0 && <div className="small muted">{s.waitlisted} waitlisted</div>}</td>
                  <td>{held.has(s.id) ? <Badge value="In your schedule" tone="ok" /> : (
                    <div className="cell-actions">
                      <button className="small" onClick={() => check(s)} disabled={busy === s.id} aria-label={`Check eligibility for ${s.label}`}>Check</button>
                      <button className="primary small" onClick={() => enroll(s.id)} disabled={s.status !== "OPEN" || busy === s.id}
                        aria-label={`Enroll in ${s.label}`}>Enroll</button>
                    </div>)}</td>
                </tr>);
            })}</tbody>
          </DataTable>)}
      </section>
    </>
  );
}
