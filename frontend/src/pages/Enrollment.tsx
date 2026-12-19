import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api, fmtDate, schedule, type Enrollment, type Section, type Term, type Violation } from "../api";
import { useLoad } from "../hooks";
import { Badge, Empty, ErrorBox, SeatBar } from "../components/ui";

interface Check { outcome: "ENROLL" | "WAITLIST" | "REJECT"; violations: Violation[]; seatsAvailable: number; waitlistLength: number }

export default function EnrollmentPage() {
  const [terms] = useLoad(() => api.get<Term[]>("/catalog/terms"));
  const [termId, setTermId] = useState<number | null>(null);
  const [q, setQ] = useState("");
  const [sections, , reloadSections] = useLoad(
    () => (termId ? api.get<Section[]>(`/catalog/terms/${termId}/sections?q=${encodeURIComponent(q)}`) : Promise.resolve([])), [termId, q]);
  const [seats, , reloadSeats] = useLoad(() => api.get<Enrollment[]>("/enrollments"));
  const [checks, setChecks] = useState<Record<number, Check>>({});
  const [error, setError] = useState<unknown>(null);
  const [flash, setFlash] = useState<string | null>(null);

  useEffect(() => {
    if (terms && termId === null) setTermId((terms.find((t) => t.enrollmentOpenNow) ?? terms[0])?.id ?? null);
  }, [terms, termId]);

  const term = terms?.find((t) => t.id === termId);
  const mine = seats?.filter((s) => s.termId === termId && (s.status === "ENROLLED" || s.status === "WAITLISTED")) ?? [];
  const held = new Set(mine.map((s) => s.sectionId));
  const refresh = () => { reloadSections(); reloadSeats(); setChecks({}); };

  const check = async (id: number) => {
    setError(null);
    try { const c = await api.post<Check>("/enrollments/validate", { sectionId: id }); setChecks({ ...checks, [id]: c }); }
    catch (e) { setError(e); }
  };
  const enroll = async (id: number) => {
    setError(null); setFlash(null);
    try {
      const e = await api.post<Enrollment>("/enrollments", { sectionId: id });
      setFlash(e.status === "WAITLISTED" ? `Added to the waitlist for ${e.sectionLabel} (#${e.waitlistPosition}).` : `Enrolled in ${e.sectionLabel}.`);
      refresh();
    } catch (e) { setError(e); }
  };
  const drop = async (s: Enrollment) => {
    const late = term && new Date() > new Date(term.dropDeadline + "T23:59:59");
    if (!confirm(`Drop ${s.sectionLabel}?${late ? " The drop deadline has passed: a W grade will be recorded." : ""}`)) return;
    try { await api.del(`/enrollments/${s.id}`); setFlash(`Dropped ${s.sectionLabel}.`); refresh(); } catch (e) { setError(e); }
  };

  return (
    <>
      <div className="pagehead">
        <div><h1>Enrollment</h1>
          {term && <div className="muted small">{term.name}: enrollment {fmtDate(term.enrollmentOpen)} – {fmtDate(term.enrollmentClose)} ·
            drop deadline {fmtDate(term.dropDeadline)} {term.enrollmentOpenNow ? <Badge value="OPEN" /> : <Badge value="CLOSED" />}</div>}</div>
        <select style={{ width: 200 }} value={termId ?? ""} onChange={(e) => setTermId(Number(e.target.value))}>
          {terms?.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
        </select>
      </div>
      {flash && <div className="alert ok">{flash}</div>}
      <ErrorBox error={error} />

      <div className="card" style={{ marginBottom: 16 }}>
        <h2>My schedule</h2>
        {mine.length === 0 ? <Empty>No classes in this term yet.</Empty> : (
          <table><tbody>{mine.map((s) => (
            <tr key={s.id}><td><Link to={`/classes/${s.sectionId}`}>{s.sectionLabel}</Link> {s.courseTitle}</td><td className="small">{schedule(s)} · {s.room}</td>
              <td className="num">{s.units} units</td><td><Badge value={s.status} />{s.waitlistPosition && <span className="small muted"> #{s.waitlistPosition}</span>}</td>
              <td className="num"><button className="danger" onClick={() => drop(s)}>Drop</button></td></tr>))}
            <tr><td colSpan={2} className="muted">Enrolled units</td><td className="num"><b>{mine.filter((s) => s.status === "ENROLLED").reduce((a, s) => a + s.units, 0)}</b></td><td colSpan={2} /></tr>
          </tbody></table>)}
      </div>

      <div className="card">
        <div className="row" style={{ marginBottom: 12 }}>
          <h2 className="grow" style={{ margin: 0 }}>Class search</h2>
          <input style={{ maxWidth: 280 }} placeholder="Course code, title or department" value={q} onChange={(e) => setQ(e.target.value)} />
        </div>
        <table>
          <thead><tr><th>Class</th><th>Instructor</th><th>Schedule</th><th>Seats</th><th></th></tr></thead>
          <tbody>{sections?.map((s) => {
            const c = checks[s.id];
            return (
              <tr key={s.id}>
                <td><b>{s.label}</b> {s.courseTitle}<div className="small muted">{s.department} · {s.units} units</div>
                  {c && <div style={{ marginTop: 6 }}><Badge value={c.outcome} />
                    {c.violations.map((v, i) => <div key={i} className="small" style={{ color: "var(--bad)" }}><code>{v.rule}</code> {v.message}</div>)}
                    {c.outcome === "WAITLIST" && <div className="small muted">Class is full; you would be #{c.waitlistLength + 1} on the waitlist.</div>}</div>}
                </td>
                <td className="small">{s.instructorName ?? "TBA"}</td>
                <td className="small">{schedule(s)}<div className="muted">{s.room}</div></td>
                <td><div className="row"><SeatBar used={s.enrolled} capacity={s.capacity} /><span className="small">{s.enrolled}/{s.capacity}</span></div>
                  {s.waitlisted > 0 && <div className="small muted">{s.waitlisted} waitlisted</div>}</td>
                <td className="num">{held.has(s.id) ? <Badge value="IN SCHEDULE" tone="ok" /> : (
                  <div className="row" style={{ justifyContent: "flex-end", flexWrap: "nowrap" }}>
                    <button onClick={() => check(s.id)}>Check</button>
                    <button className="primary" onClick={() => enroll(s.id)} disabled={s.status !== "OPEN"}>Enroll</button>
                  </div>)}</td>
              </tr>);
          })}</tbody>
        </table>
      </div>
    </>
  );
}
