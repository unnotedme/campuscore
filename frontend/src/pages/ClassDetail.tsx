import { useState, type FormEvent } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api, fmtDateTime, relativeDue, schedule, type Assignment, type Enrollment, type Material, type Section, type Submission } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { Badge, Empty, ErrorBox } from "../components/ui";

const TYPES = ["HOMEWORK", "QUIZ", "TEST", "EXAM", "PROJECT"];

export default function ClassDetail() {
  const id = Number(useParams().id);
  const { user } = useAuth();
  const navigate = useNavigate();
  const [section] = useLoad(() => api.get<Section>(`/catalog/sections/${id}`), [id]);
  const staff = user!.role === "ADMIN" || (section != null && section.instructorId === user!.id);
  const [tab, setTab] = useState("assignments");

  if (!section) return null;
  return (
    <>
      <div className="pagehead">
        <div><h1>{section.label} · {section.courseTitle}</h1>
          <div className="muted">{section.termCode} · {schedule(section)} · {section.room} · {section.instructorName ?? "Instructor TBA"}</div></div>
        {!staff && section.instructorId && <button onClick={() => navigate(`/messages?to=${section.instructorId}&section=${id}`)}>Message instructor</button>}
      </div>
      <div className="tabs">
        {["assignments", "materials", ...(staff ? ["roster"] : [])].map((t) =>
          <button key={t} className={tab === t ? "on" : ""} onClick={() => setTab(t)}>{t[0].toUpperCase() + t.slice(1)}</button>)}
      </div>
      {tab === "assignments" && <Assignments sectionId={id} staff={staff} />}
      {tab === "materials" && <Materials sectionId={id} staff={staff} />}
      {tab === "roster" && <Roster sectionId={id} />}
    </>
  );
}

function Assignments({ sectionId, staff }: { sectionId: number; staff: boolean }) {
  const [list, error, reload] = useLoad(() => api.get<Assignment[]>(`/sections/${sectionId}/assignments`), [sectionId]);
  const [open, setOpen] = useState<number | null>(null);
  return (
    <div className="stack">
      <ErrorBox error={error} />
      {staff && <NewAssignment sectionId={sectionId} onCreated={reload} />}
      <div className="card">
        {!list?.length ? <Empty>No assignments or tests yet.</Empty> : (
          <ul className="list">{list.map((a) => (
            <li key={a.id}>
              <div className="row">
                <div className="grow"><b>{a.title}</b> <Badge value={a.type} tone="grey" />
                  <div className="small muted">Due {fmtDateTime(a.dueAt)} ({relativeDue(a.dueAt)}) · {a.maxPoints} pts</div></div>
                {staff ? <span className="small">{a.submissionCount} submitted · <b>{a.ungradedCount}</b> to grade</span>
                  : a.mySubmission ? (a.mySubmission.score != null
                    ? <Badge value={`${a.mySubmission.score} / ${a.maxPoints}`} tone="ok" />
                    : <Badge value={a.mySubmission.late ? "Submitted late" : "Submitted"} tone={a.mySubmission.late ? "warn" : "ok"} />)
                  : <Badge value="Not submitted" tone={new Date(a.dueAt) < new Date() ? "bad" : "warn"} />}
                <button onClick={() => setOpen(open === a.id ? null : a.id)}>{open === a.id ? "Close" : staff ? "Submissions" : "Open"}</button>
              </div>
              {open === a.id && (
                <div style={{ marginTop: 10 }}>
                  {a.description && <p>{a.description}</p>}
                  {staff ? <Submissions assignment={a} onChange={reload} /> : <SubmitForm assignment={a} onDone={reload} />}
                </div>)}
            </li>))}
          </ul>)}
      </div>
    </div>
  );
}

function NewAssignment({ sectionId, onCreated }: { sectionId: number; onCreated: () => void }) {
  const [show, setShow] = useState(false);
  const [f, setF] = useState({ title: "", description: "", type: "HOMEWORK", dueAt: "", maxPoints: "100" });
  const [error, setError] = useState<unknown>(null);
  if (!show) return <div><button className="primary" onClick={() => setShow(true)}>+ New assignment / test</button></div>;
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    try {
      await api.post(`/sections/${sectionId}/assignments`, { ...f, dueAt: new Date(f.dueAt).toISOString(), maxPoints: Number(f.maxPoints) });
      setShow(false); setF({ ...f, title: "", description: "" }); onCreated();
    } catch (err) { setError(err); }
  };
  return (
    <form className="card" onSubmit={submit}>
      <h2>New assignment</h2><ErrorBox error={error} />
      <div className="grid g4">
        <label style={{ gridColumn: "span 2" }}>Title<input value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} required /></label>
        <label>Type<select value={f.type} onChange={(e) => setF({ ...f, type: e.target.value })}>{TYPES.map((t) => <option key={t}>{t}</option>)}</select></label>
        <label>Max points<input type="number" min="1" value={f.maxPoints} onChange={(e) => setF({ ...f, maxPoints: e.target.value })} required /></label>
      </div>
      <label>Due<input type="datetime-local" value={f.dueAt} onChange={(e) => setF({ ...f, dueAt: e.target.value })} required /></label>
      <label>Instructions<textarea value={f.description} onChange={(e) => setF({ ...f, description: e.target.value })} /></label>
      <div className="row"><button className="primary">Publish</button><button type="button" onClick={() => setShow(false)}>Cancel</button>
        <span className="small muted">Enrolled students are notified.</span></div>
    </form>
  );
}

function SubmitForm({ assignment, onDone }: { assignment: Assignment; onDone: () => void }) {
  const mine = assignment.mySubmission;
  const [content, setContent] = useState(mine?.content ?? "");
  const [file, setFile] = useState<File | null>(null);
  const [error, setError] = useState<unknown>(null);
  if (mine?.gradedAt) {
    return <div className="alert ok">Scored <b>{mine.score} / {assignment.maxPoints}</b>{mine.feedback && <> — “{mine.feedback}”</>}</div>;
  }
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const data = new FormData();
    if (content) data.append("content", content);
    if (file) data.append("file", file);
    try { await api.post(`/assignments/${assignment.id}/submissions`, data); onDone(); } catch (err) { setError(err); }
  };
  return (
    <form onSubmit={submit}>
      <ErrorBox error={error} />
      {mine && <div className="small muted" style={{ marginBottom: 6 }}>Last submitted {fmtDateTime(mine.submittedAt)}{mine.fileName && <> with {mine.fileName}</>}. Re-submitting replaces it.</div>}
      <label>Your answer<textarea value={content} onChange={(e) => setContent(e.target.value)} /></label>
      <div className="row"><input type="file" style={{ maxWidth: 320 }} onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
        <button className="primary">{mine ? "Re-submit" : "Submit"}</button></div>
    </form>
  );
}

function Submissions({ assignment, onChange }: { assignment: Assignment; onChange: () => void }) {
  const [subs, , reload] = useLoad(() => api.get<Submission[]>(`/assignments/${assignment.id}/submissions`), [assignment.id]);
  const [draft, setDraft] = useState<Record<number, { score: string; feedback: string }>>({});
  const [error, setError] = useState<unknown>(null);
  const save = async (s: Submission) => {
    const d = draft[s.id] ?? { score: String(s.score ?? ""), feedback: s.feedback ?? "" };
    try { await api.post(`/submissions/${s.id}/score`, { score: Number(d.score), feedback: d.feedback || null }); reload(); onChange(); }
    catch (err) { setError(err); }
  };
  if (!subs?.length) return <Empty>No submissions yet.</Empty>;
  return (
    <><ErrorBox error={error} />
      <table><thead><tr><th>Student</th><th>Submitted</th><th>Answer</th><th>Score</th><th>Feedback</th><th /></tr></thead>
        <tbody>{subs.map((s) => {
          const d = draft[s.id] ?? { score: s.score != null ? String(s.score) : "", feedback: s.feedback ?? "" };
          const set = (k: "score" | "feedback", v: string) => setDraft({ ...draft, [s.id]: { ...d, [k]: v } });
          return (
            <tr key={s.id}>
              <td>{s.studentName}<div className="small muted">{s.studentNumber}</div></td>
              <td className="small">{fmtDateTime(s.submittedAt)} {s.late && <Badge value="LATE" tone="warn" />}</td>
              <td className="small" style={{ maxWidth: 260 }}>{s.content}
                {s.fileName && <div><button className="link" onClick={() => api.download(`/submissions/${s.id}/download`, s.fileName!)}>{s.fileName}</button></div>}</td>
              <td style={{ width: 90 }}><input type="number" min="0" max={assignment.maxPoints} value={d.score} onChange={(e) => set("score", e.target.value)} /></td>
              <td><input value={d.feedback} onChange={(e) => set("feedback", e.target.value)} /></td>
              <td><button className="primary" onClick={() => save(s)} disabled={d.score === ""}>{s.gradedAt ? "Update" : "Save"}</button></td>
            </tr>);
        })}</tbody></table></>
  );
}

function Materials({ sectionId, staff }: { sectionId: number; staff: boolean }) {
  const [list, error, reload] = useLoad(() => api.get<Material[]>(`/sections/${sectionId}/materials`), [sectionId]);
  const [title, setTitle] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [err, setErr] = useState<unknown>(null);
  const upload = async (e: FormEvent) => {
    e.preventDefault();
    const data = new FormData();
    data.append("title", title);
    if (file) data.append("file", file);
    try { await api.post(`/sections/${sectionId}/materials`, data); setTitle(""); setFile(null); reload(); } catch (x) { setErr(x); }
  };
  return (
    <div className="stack">
      <ErrorBox error={error ?? err} />
      {staff && (
        <form className="card row" onSubmit={upload}>
          <input className="grow" placeholder="Document title" value={title} onChange={(e) => setTitle(e.target.value)} required />
          <input type="file" style={{ maxWidth: 300 }} onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
          <button className="primary">Upload</button>
        </form>)}
      <div className="card">
        {!list?.length ? <Empty>No documents yet.</Empty> : (
          <ul className="list">{list.map((m) => (
            <li key={m.id} className="row">
              <div className="grow"><b>{m.title}</b><div className="small muted">{m.description} {m.fileName} · {fmtDateTime(m.uploadedAt)}</div></div>
              {m.fileName && <button onClick={() => api.download(`/materials/${m.id}/download`, m.fileName!)}>Download</button>}
              {staff && <button className="danger" onClick={async () => { if (confirm("Delete this document?")) { await api.del(`/materials/${m.id}`); reload(); } }}>Delete</button>}
            </li>))}
          </ul>)}
      </div>
    </div>
  );
}

function Roster({ sectionId }: { sectionId: number }) {
  const [roster, error, reload] = useLoad(() => api.get<Enrollment[]>(`/enrollments/sections/${sectionId}/roster`), [sectionId]);
  const [grades, setGrades] = useState<Record<number, string>>({});
  const [err, setErr] = useState<unknown>(null);
  const [ok, setOk] = useState<string | null>(null);
  const post = async () => {
    const entries = Object.entries(grades).filter(([, g]) => g).map(([enrollmentId, grade]) => ({ enrollmentId: Number(enrollmentId), grade }));
    if (!entries.length) return;
    if (!confirm(`Post ${entries.length} final grade(s)? Students are notified and their academic standing is re-evaluated.`)) return;
    try { await api.post("/grades", { grades: entries }); setGrades({}); setOk(`${entries.length} grade(s) posted.`); reload(); } catch (x) { setErr(x); }
  };
  return (
    <div className="card">
      <ErrorBox error={error ?? err} />{ok && <div className="alert ok">{ok}</div>}
      <table>
        <thead><tr><th>Student</th><th>Status</th><th>Final grade</th></tr></thead>
        <tbody>{roster?.map((e) => (
          <tr key={e.id}>
            <td>{e.studentName}<div className="small muted">{e.studentNumber}</div></td>
            <td><Badge value={e.status} />{e.waitlistPosition && <span className="small muted"> #{e.waitlistPosition}</span>}</td>
            <td style={{ width: 160 }}>{e.status === "WAITLISTED" ? "—" : (
              <select value={grades[e.id] ?? e.grade ?? ""} onChange={(x) => setGrades({ ...grades, [e.id]: x.target.value })}>
                <option value="">—</option>{["A", "A-", "B+", "B", "B-", "C+", "C", "C-", "D", "F", "I"].map((g) => <option key={g}>{g}</option>)}
              </select>)}</td>
          </tr>))}
        </tbody>
      </table>
      <div className="row" style={{ marginTop: 12 }}><button className="primary" onClick={post} disabled={!Object.values(grades).some(Boolean)}>Post final grades</button>
        <Link to="/messages" className="small">Message a student</Link></div>
    </div>
  );
}
