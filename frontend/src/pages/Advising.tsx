import { useState, type FormEvent } from "react";
import { Link, useParams } from "react-router-dom";
import { api, fmtDate, fmtDateTime, type Advisee, type AdvisingNote, type Hold } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { Badge, DataTable, Empty, ErrorBox, Loading, Notice, PageHead, TabPanel, Tabs } from "../components/ui";
import { DegreeView } from "./Degree";
import { AccountView } from "./Records";
import Icon from "../components/Icon";

const PLAN_TONE: Record<string, string> = { DRAFT: "grey", SUBMITTED: "warn", APPROVED: "ok", RETURNED: "bad" };

/** ADV-01: caseload. Plans waiting for review come first. */
export default function Advising() {
  const { user } = useAuth();
  const [list, error] = useLoad(() => api.get<Advisee[]>("/advising/advisees"));
  const waiting = list?.filter((a) => a.planStatus === "SUBMITTED").length ?? 0;
  return (
    <>
      <PageHead title={user!.role === "ADMIN" ? "Advising" : "My advisees"}
        subtitle={list && `${list.length} students · ${waiting} plan${waiting === 1 ? "" : "s"} waiting for review`} />
      <ErrorBox error={error} />
      <section className="card" aria-label="Advisees">
        {!list ? <Loading /> : !list.length ? <Empty>No students are assigned yet.</Empty> : (
          <DataTable label="Advisee list">
            <thead><tr><th>Student</th><th>Program</th><th>Status</th><th className="num">GPA</th><th className="num">Units</th><th>Holds</th><th>Plan</th>{user!.role === "ADMIN" && <th>Advisor</th>}</tr></thead>
            <tbody>{list.map((a) => (
              <tr key={a.studentId}>
                <td><Link to={`/advising/${a.studentId}`}>{a.fullName}</Link><div className="small muted">{a.studentNumber}</div></td>
                <td>{a.programCode}</td><td><Badge value={a.status} /></td>
                <td className="num">{a.gpa?.toFixed(2) ?? "—"}</td><td className="num">{a.unitsEarned ?? 0}</td>
                <td>{a.activeHolds > 0 ? <Badge value={`${a.activeHolds} active`} tone="bad" /> : <span className="muted">None</span>}</td>
                <td>{a.planStatus ? <Badge value={a.planStatus} tone={PLAN_TONE[a.planStatus]} /> : <span className="muted">No plan</span>}</td>
                {user!.role === "ADMIN" && <td>{a.advisorName}</td>}
              </tr>))}
            </tbody>
          </DataTable>)}
      </section>
    </>
  );
}

interface TranscriptHead { studentId: number; studentNumber: string; studentName: string; program?: string; status: string; cumulativeGpa?: number; unitsEarned: number }

/** One student's record as an advisor (or the registrar) sees it. */
export function AdviseeDetail() {
  const id = Number(useParams().id);
  const { user } = useAuth();
  const admin = user!.role === "ADMIN";
  const [head, error] = useLoad(() => api.get<TranscriptHead>(`/grades/transcript/${id}`), [id]);
  const [tab, setTab] = useState("degree");
  const [docError, setDocError] = useState<unknown>(null);
  const tabs = [{ id: "degree", label: "Degree & plan" }, { id: "notes", label: "Notes" }, { id: "holds", label: "Holds" },
    ...(admin ? [{ id: "account", label: "Account" }, { id: "advisor", label: "Advisor" }] : [])];
  if (error) return <><PageHead title="Student" /><ErrorBox error={error} /></>;
  if (!head) return <><PageHead title="Student" /><Loading /></>;
  return (
    <>
      <p className="small" style={{ margin: "0 0 6px" }}><Link to="/advising">← {admin ? "Advising" : "My advisees"}</Link></p>
      <PageHead title={head.studentName} subtitle={<>{head.studentNumber}{head.program && <> · {head.program}</>} · GPA {head.cumulativeGpa?.toFixed(2) ?? "—"} · {head.unitsEarned} units</>}
        actions={<>
          <Badge value={head.status} />
          <button onClick={() => api.download(`/students/${id}/transcript.pdf`, "transcript.pdf").catch(setDocError)}><Icon name="download" size={18} />Transcript PDF</button>
        </>} />
      <ErrorBox error={docError} />
      <Tabs id="adv" label="Student record" tabs={tabs} value={tab} onChange={setTab} />
      <TabPanel id="adv" value={tab}>
        {tab === "degree" && <DegreeView studentId={id} />}
        {tab === "notes" && <Notes studentId={id} />}
        {tab === "holds" && <Holds studentId={id} />}
        {tab === "account" && <AccountAdmin studentId={id} />}
        {tab === "advisor" && <AssignAdvisor studentId={id} />}
      </TabPanel>
    </>
  );
}

function Notes({ studentId }: { studentId: number }) {
  const [list, error, reload] = useLoad(() => api.get<AdvisingNote[]>(`/advising/students/${studentId}/notes`), [studentId]);
  const [body, setBody] = useState("");
  const [shared, setShared] = useState(false);
  const [err, setErr] = useState<unknown>(null);
  const add = async (e: FormEvent) => {
    e.preventDefault(); setErr(null);
    try { await api.post(`/advising/students/${studentId}/notes`, { body, visibleToStudent: shared }); setBody(""); reload(); } catch (x) { setErr(x); }
  };
  return (
    <div className="stack">
      <form className="card stack" onSubmit={add} aria-label="New advising note">
        <ErrorBox error={err ?? error} />
        <label>New note<textarea rows={3} maxLength={4000} value={body} onChange={(e) => setBody(e.target.value)} required /></label>
        <div className="row">
          <label className="row" style={{ margin: 0, fontWeight: 500 }}><input type="checkbox" style={{ width: "auto", minHeight: 0 }} checked={shared} onChange={(e) => setShared(e.target.checked)} />
            Share with the student (they get a notification)</label>
          <button className="primary">Add note</button>
        </div>
      </form>
      <section className="card" aria-label="Notes">
        {!list ? <Loading /> : !list.length ? <Empty>No notes yet.</Empty> : (
          <ul className="list">{list.map((n) => (
            <li key={n.id} className="list-row">
              <div className="grow"><div style={{ whiteSpace: "pre-wrap" }}>{n.body}</div>
                <div className="small muted">{n.author} · {fmtDateTime(n.createdAt)} · {n.visibleToStudent ? "shared with student" : "private"}</div></div>
              <button className="small" onClick={async () => { if (confirm("Delete this note?")) { await api.del(`/advising/notes/${n.id}`); reload(); } }}>
                Delete<span className="sr-only"> note from {fmtDate(n.createdAt)}</span></button>
            </li>))}
          </ul>)}
      </section>
    </div>
  );
}

function Holds({ studentId }: { studentId: number }) {
  const { user } = useAuth();
  const [list, error, reload] = useLoad(() => api.get<Hold[]>(`/students/${studentId}/holds`), [studentId]);
  const types = user!.role === "ADMIN" ? ["REGISTRAR", "DOCUMENTS", "FINANCIAL", "CONDUCT", "ADVISING"] : ["ADVISING"];
  const [f, setF] = useState({ holdType: types[0], reason: "", blocksEnrollment: true });
  const [err, setErr] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const place = async (e: FormEvent) => {
    e.preventDefault(); setErr(null); setDone(null);
    try { await api.post(`/students/${studentId}/holds`, f); setDone("Hold placed."); setF({ ...f, reason: "" }); reload(); } catch (x) { setErr(x); }
  };
  const release = async (h: Hold) => {
    setErr(null); setDone(null);
    try { await api.post(`/holds/${h.id}/release`); setDone(`${h.holdType.toLowerCase()} hold released.`); reload(); } catch (x) { setErr(x); }
  };
  return (
    <div className="stack">
      <ErrorBox error={err ?? error} /><Notice>{done}</Notice>
      <section className="card" aria-label="Holds">
        {!list ? <Loading /> : !list.length ? <Empty>No holds, past or present.</Empty> : (
          <DataTable label="Hold history">
            <thead><tr><th>Type</th><th>Reason</th><th>Placed</th><th>Status</th><th><span className="sr-only">Actions</span></th></tr></thead>
            <tbody>{list.map((h) => (
              <tr key={h.id}><td>{h.holdType} {h.blocksEnrollment && <Badge value="Blocks" tone="bad" />}</td><td>{h.reason}</td>
                <td className="small">{fmtDate(h.placedAt)} {h.placedBy && <>· {h.placedBy}</>}</td>
                <td>{h.releasedAt ? <span className="small muted">Released {fmtDate(h.releasedAt)} by {h.releasedBy}</span> : <Badge value="Active" tone="warn" />}</td>
                <td>{!h.releasedAt && <button className="small" onClick={() => release(h)}>Release<span className="sr-only"> {h.holdType} hold</span></button>}</td></tr>))}
            </tbody>
          </DataTable>)}
      </section>
      <form className="card stack" onSubmit={place} aria-labelledby="hold-new">
        <h2 id="hold-new">Place a hold</h2>
        <div className="grid g2">
          <label>Type<select value={f.holdType} onChange={(e) => setF({ ...f, holdType: e.target.value })}>{types.map((t) => <option key={t}>{t}</option>)}</select></label>
          <label className="row" style={{ alignSelf: "end", fontWeight: 500 }}><input type="checkbox" style={{ width: "auto", minHeight: 0 }} checked={f.blocksEnrollment}
            onChange={(e) => setF({ ...f, blocksEnrollment: e.target.checked })} />Blocks enrollment</label>
        </div>
        <label>Reason (the student sees this)<input value={f.reason} onChange={(e) => setF({ ...f, reason: e.target.value })} required maxLength={500} /></label>
        <div className="form-actions"><button className="primary">Place hold</button></div>
      </form>
    </div>
  );
}

function AccountAdmin({ studentId }: { studentId: number }) {
  const [key, setKey] = useState(0);
  const [f, setF] = useState({ kind: "PAYMENT", description: "", amount: "" });
  const [err, setErr] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const record = async (e: FormEvent) => {
    e.preventDefault(); setErr(null); setDone(null);
    try { await api.post(`/students/${studentId}/account`, { ...f, amount: Number(f.amount) }); setDone("Entry recorded."); setF({ ...f, description: "", amount: "" }); setKey(key + 1); }
    catch (x) { setErr(x); }
  };
  return (
    <div className="stack">
      <AccountView key={key} path={`/students/${studentId}/account`} />
      <form className="card stack" onSubmit={record} aria-labelledby="entry-new">
        <h2 id="entry-new">Record a payment or charge</h2>
        <ErrorBox error={err} /><Notice>{done}</Notice>
        <div className="grid g3">
          <label>Kind<select value={f.kind} onChange={(e) => setF({ ...f, kind: e.target.value })}>
            <option value="PAYMENT">Payment</option><option value="FEE">Fee</option><option value="ADJUSTMENT">Adjustment</option></select></label>
          <label>Description<input value={f.description} onChange={(e) => setF({ ...f, description: e.target.value })} required /></label>
          <label>Amount (USD)<input type="number" step="0.01" value={f.amount} onChange={(e) => setF({ ...f, amount: e.target.value })} required /></label>
        </div>
        <p className="small muted" style={{ margin: 0 }}>Enter payments as positive amounts; adjustments can be negative (credit) or positive.</p>
        <div className="form-actions"><button className="primary">Record</button></div>
      </form>
    </div>
  );
}

function AssignAdvisor({ studentId }: { studentId: number }) {
  const [advisors] = useLoad(() => api.get<{ id: number; fullName: string; department?: string; advisees: number }[]>("/advising/advisors"));
  const [choice, setChoice] = useState("");
  const [done, setDone] = useState<string | null>(null);
  const [err, setErr] = useState<unknown>(null);
  const save = async (e: FormEvent) => {
    e.preventDefault(); setErr(null);
    try { await api.put(`/advising/students/${studentId}/advisor`, { advisorId: choice ? Number(choice) : null }); setDone("Advisor saved."); } catch (x) { setErr(x); }
  };
  return (
    <form className="card stack" onSubmit={save} aria-label="Assign advisor">
      <ErrorBox error={err} /><Notice>{done}</Notice>
      <label>Advisor<select value={choice} onChange={(e) => setChoice(e.target.value)}>
        <option value="">No advisor</option>
        {advisors?.map((a) => <option key={a.id} value={a.id}>{a.fullName}{a.department && ` · ${a.department}`} ({a.advisees} advisees)</option>)}
      </select></label>
      <div className="form-actions"><button className="primary">Save</button></div>
    </form>
  );
}
