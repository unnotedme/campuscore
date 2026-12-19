import { useState, type FormEvent } from "react";
import { api, fmtDateTime, type Program, type Student } from "../../api";
import { useLoad } from "../../hooks";
import { Badge, Empty, ErrorBox } from "../../components/ui";

const STATUSES = ["APPLICANT", "ACTIVE", "ON_LEAVE", "PROBATION", "SUSPENDED", "WITHDRAWN", "GRADUATED"];
interface History { fromStatus?: string; toStatus: string; reason?: string; changedBy: string; changedAt: string }

export default function AdminStudents() {
  const [q, setQ] = useState("");
  const [status, setStatus] = useState("");
  const [programId, setProgramId] = useState("");
  const [programs] = useLoad(() => api.get<Program[]>("/catalog/programs"));
  const [list, error, reload] = useLoad(() => api.get<Student[]>(
    `/students?q=${encodeURIComponent(q)}${status ? `&status=${status}` : ""}${programId ? `&programId=${programId}` : ""}`), [q, status, programId]);
  const [selected, setSelected] = useState<number | null>(null);
  const [creating, setCreating] = useState(false);

  return (
    <>
      <div className="pagehead"><h1>Students</h1><button className="primary" onClick={() => setCreating(true)}>+ New student</button></div>
      <ErrorBox error={error} />
      {creating && <CreateStudent programs={programs ?? []} onDone={() => { setCreating(false); reload(); }} />}
      <div className="card" style={{ marginBottom: 16 }}>
        <div className="row" style={{ marginBottom: 10 }}>
          <input className="grow" placeholder="Search name, e-mail or student number" value={q} onChange={(e) => setQ(e.target.value)} />
          <select style={{ width: 170 }} value={status} onChange={(e) => setStatus(e.target.value)}><option value="">All statuses</option>{STATUSES.map((s) => <option key={s}>{s}</option>)}</select>
          <select style={{ width: 220 }} value={programId} onChange={(e) => setProgramId(e.target.value)}><option value="">All programs</option>{programs?.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}</select>
        </div>
        <table>
          <thead><tr><th>Number</th><th>Name</th><th>Program</th><th>Status</th><th className="num">GPA</th><th className="num">Units</th></tr></thead>
          <tbody>{list?.map((s) => (
            <tr key={s.id} style={{ cursor: "pointer", background: s.id === selected ? "var(--brand-soft)" : undefined }} onClick={() => setSelected(s.id)}>
              <td>{s.studentNumber}</td><td>{s.fullName}<div className="small muted">{s.email}</div></td><td>{s.programCode ?? "—"}</td>
              <td><Badge value={s.status} /></td><td className="num">{s.gpa?.toFixed(2) ?? "—"}</td><td className="num">{s.unitsEarned}</td></tr>))}
          </tbody>
        </table>
        {list?.length === 0 && <Empty>No students match.</Empty>}
      </div>
      {selected && <StudentDetail id={selected} programs={programs ?? []} onChange={reload} />}
    </>
  );
}

function StudentDetail({ id, programs, onChange }: { id: number; programs: Program[]; onChange: () => void }) {
  const [s, , reload] = useLoad(() => api.get<Student>(`/students/${id}`), [id]);
  const [history, , reloadHistory] = useLoad(() => api.get<History[]>(`/students/${id}/status-history`), [id]);
  const [next, setNext] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState<unknown>(null);
  if (!s) return null;
  const refresh = () => { reload(); reloadHistory(); onChange(); };
  const change = async (e: FormEvent) => {
    e.preventDefault(); setError(null);
    try { await api.post(`/students/${id}/status`, { status: next, reason }); setNext(""); setReason(""); refresh(); } catch (err) { setError(err); }
  };
  const setProgram = async (pid: string) => {
    try { await api.put(`/students/${id}`, { programId: Number(pid) }); refresh(); } catch (err) { setError(err); }
  };
  return (
    <div className="grid g2">
      <div className="card">
        <h2>{s.fullName} <Badge value={s.status} /></h2>
        <ErrorBox error={error} />
        <label>Program<select value={s.programId ?? ""} onChange={(e) => setProgram(e.target.value)}>
          <option value="" disabled>—</option>{programs.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}</select></label>
        <form onSubmit={change}>
          <div className="row">
            <select style={{ width: 170 }} value={next} onChange={(e) => setNext(e.target.value)} required>
              <option value="">Change status…</option>{STATUSES.filter((x) => x !== s.status).map((x) => <option key={x}>{x}</option>)}</select>
            <input className="grow" placeholder="Reason (required)" value={reason} onChange={(e) => setReason(e.target.value)} required />
            <button className="primary">Apply</button>
          </div>
          <p className="small muted">Suspending, withdrawing or placing on leave drops all current seats and promotes waitlisted students.</p>
        </form>
        <div className="small muted">{s.phone} · {s.address}</div>
      </div>
      <div className="card"><h2>Status history</h2>
        <table><tbody>{history?.map((h, i) => (
          <tr key={i}><td className="small">{fmtDateTime(h.changedAt)}</td><td><Badge value={h.toStatus} /></td><td className="small">{h.reason}<div className="muted">{h.changedBy}</div></td></tr>))}</tbody></table>
      </div>
    </div>
  );
}

function CreateStudent({ programs, onDone }: { programs: Program[]; onDone: () => void }) {
  const [f, setF] = useState({ fullName: "", email: "", initialPassword: "", programId: "" });
  const [error, setError] = useState<unknown>(null);
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    try { await api.post("/students", { ...f, programId: f.programId ? Number(f.programId) : null }); onDone(); } catch (err) { setError(err); }
  };
  return (
    <form className="card" style={{ marginBottom: 16 }} onSubmit={submit}>
      <h2>New student (created as Applicant)</h2><ErrorBox error={error} />
      <div className="grid g4">
        <label>Full name<input value={f.fullName} onChange={(e) => setF({ ...f, fullName: e.target.value })} required /></label>
        <label>E-mail<input type="email" value={f.email} onChange={(e) => setF({ ...f, email: e.target.value })} required /></label>
        <label>Initial password<input minLength={8} value={f.initialPassword} onChange={(e) => setF({ ...f, initialPassword: e.target.value })} required /></label>
        <label>Program<select value={f.programId} onChange={(e) => setF({ ...f, programId: e.target.value })}><option value="">—</option>{programs.map((p) => <option key={p.id} value={p.id}>{p.code}</option>)}</select></label>
      </div>
      <div className="row"><button className="primary">Create</button><button type="button" onClick={onDone}>Cancel</button></div>
    </form>
  );
}
