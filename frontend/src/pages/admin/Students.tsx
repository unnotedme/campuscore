import { useEffect, useRef, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { api, fmtDateTime, type Program, type Student } from "../../api";
import { useLoad } from "../../hooks";
import { Badge, DataTable, Empty, ErrorBox, Loading, Notice, PageHead } from "../../components/ui";
import Icon from "../../components/Icon";

const STATUSES = ["APPLICANT", "ACTIVE", "ON_LEAVE", "PROBATION", "SUSPENDED", "WITHDRAWN", "GRADUATED"];
const pretty = (s: string) => s[0] + s.slice(1).toLowerCase().replace("_", " ");
interface History { fromStatus?: string; toStatus: string; reason?: string; changedBy: string; changedAt: string }

export default function AdminStudents() {
  const [q, setQ] = useState("");
  const [query, setQuery] = useState("");
  const [status, setStatus] = useState("");
  const [programId, setProgramId] = useState("");
  const [programs] = useLoad(() => api.get<Program[]>("/catalog/programs"));
  const [list, error, reload] = useLoad(() => api.get<Student[]>(
    `/students?q=${encodeURIComponent(query)}${status ? `&status=${status}` : ""}${programId ? `&programId=${programId}` : ""}`), [query, status, programId]);
  const [selected, setSelected] = useState<number | null>(null);
  const [creating, setCreating] = useState(false);
  const [created, setCreated] = useState<string | null>(null);
  const detail = useRef<HTMLDivElement>(null);
  useEffect(() => { const t = setTimeout(() => setQuery(q), 250); return () => clearTimeout(t); }, [q]);

  const open = (id: number) => {
    setSelected(id);
    requestAnimationFrame(() => { detail.current?.scrollIntoView({ block: "start" }); detail.current?.querySelector<HTMLElement>("h2")?.focus(); });
  };

  return (
    <>
      <PageHead title="Students" subtitle="Search records, change program or status"
        actions={<button className="primary" onClick={() => setCreating(true)} aria-expanded={creating}><Icon name="plus" size={18} />New student</button>} />
      <ErrorBox error={error} /><Notice>{created}</Notice>
      {creating && <CreateStudent programs={programs ?? []} onDone={(name) => { setCreating(false); if (name) { setCreated(`Created ${name} as an applicant.`); reload(); } }} />}
      <section className="card" style={{ marginBottom: 16 }} aria-label="Student search">
        <div className="toolbar" role="search">
          <label>Search<input type="search" placeholder="Name, e-mail or student number" value={q} onChange={(e) => setQ(e.target.value)} /></label>
          <label className="narrow">Status<select value={status} onChange={(e) => setStatus(e.target.value)}><option value="">All statuses</option>{STATUSES.map((s) => <option key={s} value={s}>{pretty(s)}</option>)}</select></label>
          <label className="narrow">Program<select value={programId} onChange={(e) => setProgramId(e.target.value)}><option value="">All programs</option>{programs?.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}</select></label>
        </div>
        <p className="small muted" aria-live="polite" style={{ margin: "0 0 8px" }}>{list && `${list.length} student${list.length === 1 ? "" : "s"}`}</p>
        {!list ? <Loading /> : list.length === 0 ? <Empty>No students match.</Empty> : (
          <DataTable label="Students">
            <thead><tr><th>Name</th><th>Number</th><th>Program</th><th>Status</th><th className="num">GPA</th><th className="num">Units</th></tr></thead>
            <tbody>{list.map((s) => (
              <tr key={s.id} className={s.id === selected ? "selected" : undefined}>
                <td><button className="link" style={{ fontWeight: 600 }} onClick={() => open(s.id)} aria-current={s.id === selected ? "true" : undefined}>{s.fullName}</button>
                  <div className="small muted">{s.email}</div></td>
                <td>{s.studentNumber}</td><td>{s.programCode ?? "—"}</td>
                <td><Badge value={s.status} /></td><td className="num">{s.gpa?.toFixed(2) ?? "—"}</td><td className="num">{s.unitsEarned}</td></tr>))}
            </tbody>
          </DataTable>)}
      </section>
      <div ref={detail}>{selected && <StudentDetail id={selected} programs={programs ?? []} onChange={reload} />}</div>
    </>
  );
}

function StudentDetail({ id, programs, onChange }: { id: number; programs: Program[]; onChange: () => void }) {
  const [s, , reload] = useLoad(() => api.get<Student>(`/students/${id}`), [id]);
  const [history, , reloadHistory] = useLoad(() => api.get<History[]>(`/students/${id}/status-history`), [id]);
  const [next, setNext] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  if (!s) return <Loading />;
  const refresh = () => { reload(); reloadHistory(); onChange(); };
  const change = async (e: FormEvent) => {
    e.preventDefault(); setError(null); setDone(null);
    try { await api.post(`/students/${id}/status`, { status: next, reason }); setDone(`Status changed to ${pretty(next)}.`); setNext(""); setReason(""); refresh(); } catch (err) { setError(err); }
  };
  const setProgram = async (pid: string) => {
    setError(null); setDone(null);
    try { await api.put(`/students/${id}`, { programId: Number(pid) }); setDone("Program updated."); refresh(); } catch (err) { setError(err); }
  };
  return (
    <div className="grid g2">
      <section className="card" aria-labelledby="stu-title">
        <h2 id="stu-title" tabIndex={-1}>{s.fullName} <Badge value={s.status} /></h2>
        <p className="small" style={{ marginTop: -6 }}><Link to={`/advising/${s.id}`}>Open full record</Link> (degree audit, holds, account, advisor)</p>
        <p className="small muted" style={{ marginTop: -6 }}>{s.studentNumber} · {s.email}{s.phone && <> · {s.phone}</>}{s.address && <> · {s.address}</>}</p>
        <ErrorBox error={error} /><Notice>{done}</Notice>
        <label>Program<select value={s.programId ?? ""} onChange={(e) => setProgram(e.target.value)}>
          <option value="" disabled>Not set</option>{programs.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}</select></label>
        <form onSubmit={change} aria-labelledby="status-change">
          <h3 id="status-change">Change status</h3>
          <div className="toolbar" style={{ marginBottom: 6 }}>
            <label className="narrow">New status<select value={next} onChange={(e) => setNext(e.target.value)} required>
              <option value="">Choose…</option>{STATUSES.filter((x) => x !== s.status).map((x) => <option key={x} value={x}>{pretty(x)}</option>)}</select></label>
            <label>Reason<input value={reason} onChange={(e) => setReason(e.target.value)} required aria-describedby="status-hint" /></label>
            <button className="primary">Apply</button>
          </div>
          <p className="small muted" id="status-hint">Suspending, withdrawing or placing on leave drops all current seats and promotes waitlisted students.</p>
        </form>
      </section>
      <section className="card" aria-labelledby="stu-hist"><h2 id="stu-hist">Status history</h2>
        <DataTable label={`Status history for ${s.fullName}`}>
          <thead><tr><th>Date</th><th>Status</th><th>Reason</th></tr></thead>
          <tbody>{history?.map((h, i) => (
            <tr key={i}><td className="small">{fmtDateTime(h.changedAt)}</td><td><Badge value={h.toStatus} /></td><td className="small">{h.reason}<div className="muted">{h.changedBy}</div></td></tr>))}</tbody>
        </DataTable>
      </section>
    </div>
  );
}

function CreateStudent({ programs, onDone }: { programs: Program[]; onDone: (name?: string) => void }) {
  const [f, setF] = useState({ fullName: "", email: "", initialPassword: "", programId: "" });
  const [error, setError] = useState<unknown>(null);
  const submit = async (e: FormEvent) => {
    e.preventDefault(); setError(null);
    try { await api.post("/students", { ...f, programId: f.programId ? Number(f.programId) : null }); onDone(f.fullName); } catch (err) { setError(err); }
  };
  return (
    <form className="card" style={{ marginBottom: 16 }} onSubmit={submit} aria-labelledby="new-stu">
      <h2 id="new-stu">New student</h2>
      <p className="small muted" style={{ marginTop: -6 }}>The record starts in Applicant status.</p>
      <ErrorBox error={error} />
      <div className="grid g4 form-grid">
        <label>Full name<input autoComplete="off" value={f.fullName} onChange={(e) => setF({ ...f, fullName: e.target.value })} required autoFocus /></label>
        <label>E-mail<input type="email" autoComplete="off" value={f.email} onChange={(e) => setF({ ...f, email: e.target.value })} required /></label>
        <label>Initial password<input type="password" autoComplete="new-password" minLength={8} value={f.initialPassword} onChange={(e) => setF({ ...f, initialPassword: e.target.value })} required /></label>
        <label>Program<select value={f.programId} onChange={(e) => setF({ ...f, programId: e.target.value })}><option value="">Not set</option>{programs.map((p) => <option key={p.id} value={p.id}>{p.code}</option>)}</select></label>
      </div>
      <div className="form-actions"><button className="primary">Create student</button><button type="button" onClick={() => onDone()}>Cancel</button></div>
    </form>
  );
}
