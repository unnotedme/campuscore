import { useId, useState, type FormEvent } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api, fmtDateTime, relativeDue, schedule, type Assignment, type Enrollment, type Material, type Section, type Submission } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { Badge, DataTable, Empty, ErrorBox, Loading, Notice, PageHead, TabPanel, Tabs } from "../components/ui";
import Icon from "../components/Icon";
import { AnnouncementsTab, AttendanceTab, EvaluationResultsTab, GradebookTab, MyGradeTab } from "./ClassTeaching";

const TYPES = ["HOMEWORK", "QUIZ", "TEST", "EXAM", "PROJECT"];
const cap = (s: string) => s[0] + s.slice(1).toLowerCase();

export default function ClassDetail() {
  const id = Number(useParams().id);
  const { user } = useAuth();
  const navigate = useNavigate();
  const [section, error] = useLoad(() => api.get<Section>(`/catalog/sections/${id}`), [id]);
  const staff = user!.role === "ADMIN" || (section != null && section.instructorId === user!.id);
  const [tab, setTab] = useState("assignments");

  if (error) return <><PageHead title="Class" /><ErrorBox error={error} /></>;
  if (!section) return <><PageHead title="Class" /><Loading /></>;
  const tabs = [{ id: "assignments", label: "Assignments & tests" }, { id: "materials", label: "Documents" }, { id: "news", label: "Announcements" },
    ...(staff ? [{ id: "roster", label: "Roster & grades" }, { id: "gradebook", label: "Gradebook" }, { id: "attendance", label: "Attendance" }, { id: "evaluation", label: "Evaluations" }]
      : [{ id: "mygrade", label: "My grade" }])];
  return (
    <>
      <p className="small" style={{ margin: "0 0 6px" }}><Link to="/classes">← {user!.role === "PROFESSOR" ? "Teaching" : "My classes"}</Link></p>
      <PageHead title={<>{section.label} <span className="muted" style={{ fontWeight: 500 }}>· {section.courseTitle}</span></>}
        subtitle={<>{section.termCode} · {schedule(section) || "Schedule TBA"} · {section.room} · {section.instructorName ?? "Instructor TBA"}</>}
        actions={!staff && section.instructorId && <button onClick={() => navigate(`/messages?to=${section.instructorId}&section=${id}`)}><Icon name="messages" size={18} />Message instructor</button>} />
      <Tabs id="class" label="Class sections" tabs={tabs} value={tab} onChange={setTab} />
      <TabPanel id="class" value={tab}>
        {tab === "assignments" && <Assignments sectionId={id} staff={staff} />}
        {tab === "materials" && <Materials sectionId={id} staff={staff} />}
        {tab === "roster" && <Roster sectionId={id} />}
        {tab === "news" && <AnnouncementsTab sectionId={id} staff={staff} />}
        {tab === "gradebook" && <GradebookTab sectionId={id} />}
        {tab === "attendance" && <AttendanceTab sectionId={id} />}
        {tab === "evaluation" && <EvaluationResultsTab sectionId={id} />}
        {tab === "mygrade" && <MyGradeTab sectionId={id} />}
      </TabPanel>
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
        {!list ? <Loading /> : !list.length ? <Empty>No assignments or tests yet.</Empty> : (
          <ul className="list">{list.map((a) => {
            const panel = `assignment-${a.id}`;
            return (
              <li key={a.id}>
                <div className="list-row">
                  <div className="grow"><h2 style={{ display: "inline", margin: 0, fontSize: "1rem" }}>{a.title}</h2> <Badge value={cap(a.type)} tone="grey" />
                    <div className="small muted">Due {fmtDateTime(a.dueAt)} ({relativeDue(a.dueAt)}) · {a.maxPoints} points</div></div>
                  {staff ? <span className="small">{a.submissionCount} submitted · <b>{a.ungradedCount}</b> to grade</span>
                    : a.mySubmission ? (a.mySubmission.score != null
                      ? <Badge value={`Scored ${a.mySubmission.score} / ${a.maxPoints}`} tone="ok" />
                      : <Badge value={a.mySubmission.late ? "Submitted late" : "Submitted"} tone={a.mySubmission.late ? "warn" : "ok"} />)
                    : <Badge value={new Date(a.dueAt) < new Date() ? "Missing" : "Not submitted"} tone={new Date(a.dueAt) < new Date() ? "bad" : "warn"} />}
                  <button className="small" aria-expanded={open === a.id} aria-controls={panel} onClick={() => setOpen(open === a.id ? null : a.id)}>
                    {open === a.id ? "Close" : staff ? "Submissions" : "Open"}<span className="sr-only">: {a.title}</span></button>
                </div>
                {open === a.id && (
                  <div id={panel} style={{ marginTop: 12 }}>
                    {a.description && <p style={{ marginTop: 0 }}>{a.description}</p>}
                    {staff ? <Submissions assignment={a} onChange={reload} /> : <SubmitForm assignment={a} onDone={reload} />}
                  </div>)}
              </li>);
          })}
          </ul>)}
      </div>
    </div>
  );
}

function NewAssignment({ sectionId, onCreated }: { sectionId: number; onCreated: () => void }) {
  const [show, setShow] = useState(false);
  const [f, setF] = useState({ title: "", description: "", type: "HOMEWORK", dueAt: "", maxPoints: "100" });
  const [error, setError] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  if (!show) return <div><Notice>{done}</Notice><button className="primary" onClick={() => { setShow(true); setDone(null); }}><Icon name="plus" size={18} />New assignment or test</button></div>;
  const submit = async (e: FormEvent) => {
    e.preventDefault(); setError(null);
    try {
      await api.post(`/sections/${sectionId}/assignments`, { ...f, dueAt: new Date(f.dueAt).toISOString(), maxPoints: Number(f.maxPoints) });
      setShow(false); setDone(`Published “${f.title}”. Enrolled students were notified.`); setF({ ...f, title: "", description: "" }); onCreated();
    } catch (err) { setError(err); }
  };
  return (
    <form className="card" onSubmit={submit} aria-labelledby="new-asg">
      <h2 id="new-asg">New assignment or test</h2><ErrorBox error={error} />
      <div className="grid g4 form-grid">
        <label className="span2">Title<input value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} required autoFocus /></label>
        <label>Type<select value={f.type} onChange={(e) => setF({ ...f, type: e.target.value })}>{TYPES.map((t) => <option key={t} value={t}>{cap(t)}</option>)}</select></label>
        <label>Max points<input type="number" min="1" value={f.maxPoints} onChange={(e) => setF({ ...f, maxPoints: e.target.value })} required /></label>
      </div>
      <label>Due<input type="datetime-local" value={f.dueAt} onChange={(e) => setF({ ...f, dueAt: e.target.value })} required /></label>
      <label>Instructions<textarea value={f.description} onChange={(e) => setF({ ...f, description: e.target.value })} /></label>
      <div className="form-actions"><button className="primary">Publish</button><button type="button" onClick={() => setShow(false)}>Cancel</button>
        <span className="small muted">Enrolled students are notified.</span></div>
    </form>
  );
}

function SubmitForm({ assignment, onDone }: { assignment: Assignment; onDone: () => void }) {
  const mine = assignment.mySubmission;
  const [content, setContent] = useState(mine?.content ?? "");
  const [file, setFile] = useState<File | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const uid = useId();
  if (mine?.gradedAt) {
    return <div className="alert ok">Scored <b>{mine.score} / {assignment.maxPoints}</b>{mine.feedback && <> — “{mine.feedback}”</>}</div>;
  }
  const submit = async (e: FormEvent) => {
    e.preventDefault(); setBusy(true); setError(null);
    const data = new FormData();
    if (content) data.append("content", content);
    if (file) data.append("file", file);
    try { await api.post(`/assignments/${assignment.id}/submissions`, data); onDone(); } catch (err) { setError(err); }
    finally { setBusy(false); }
  };
  return (
    <form onSubmit={submit}>
      <ErrorBox error={error} />
      {mine && <p className="small muted" style={{ marginTop: 0 }}>Last submitted {fmtDateTime(mine.submittedAt)}{mine.fileName && <> with {mine.fileName}</>}. Submitting again replaces it.</p>}
      <label htmlFor={`${uid}-a`}>Your answer</label>
      <textarea id={`${uid}-a`} value={content} onChange={(e) => setContent(e.target.value)} style={{ marginBottom: 12 }} />
      <div className="form-actions">
        <label style={{ margin: 0, flex: "1 1 240px" }}>Attach a file <span className="hint" style={{ display: "inline" }}>(optional, max 10 MB)</span>
          <input type="file" onChange={(e) => setFile(e.target.files?.[0] ?? null)} /></label>
        <button className="primary" disabled={busy}>{busy ? "Submitting…" : mine ? "Submit again" : "Submit"}</button>
      </div>
    </form>
  );
}

function Submissions({ assignment, onChange }: { assignment: Assignment; onChange: () => void }) {
  const [subs, , reload] = useLoad(() => api.get<Submission[]>(`/assignments/${assignment.id}/submissions`), [assignment.id]);
  const [draft, setDraft] = useState<Record<number, { score: string; feedback: string }>>({});
  const [error, setError] = useState<unknown>(null);
  const [saved, setSaved] = useState<string | null>(null);
  const save = async (s: Submission) => {
    const d = draft[s.id] ?? { score: String(s.score ?? ""), feedback: s.feedback ?? "" };
    setError(null);
    try { await api.post(`/submissions/${s.id}/score`, { score: Number(d.score), feedback: d.feedback || null }); setSaved(`Saved score for ${s.studentName}.`); reload(); onChange(); }
    catch (err) { setError(err); }
  };
  // AI-07: a draft for the instructor to edit; nothing is saved or sent until they press Save.
  const [drafting, setDrafting] = useState<number | null>(null);
  const draftFeedback = async (s: Submission) => {
    setError(null); setDrafting(s.id);
    try {
      const d = await api.post<{ feedback: string; suggestedScore?: number; source: string }>(`/ai/feedback-draft/${s.id}`);
      const cur = draft[s.id] ?? { score: s.score != null ? String(s.score) : "", feedback: s.feedback ?? "" };
      setDraft({ ...draft, [s.id]: { score: cur.score || (d.suggestedScore != null ? String(d.suggestedScore) : ""), feedback: d.feedback } });
      setSaved(`Draft feedback for ${s.studentName} is in the feedback box${d.source === "template" ? " (template: AI is off)" : ""}. Edit it, then save.`);
    } catch (err) { setError(err); } finally { setDrafting(null); }
  };
  if (!subs) return <Loading />;
  if (!subs.length) return <Empty>No submissions yet.</Empty>;
  return (
    <><ErrorBox error={error} /><Notice>{saved}</Notice>
      <DataTable label={`Submissions for ${assignment.title}`}>
        <thead><tr><th>Student</th><th>Submitted</th><th>Answer</th><th>Score</th><th>Feedback</th><th><span className="sr-only">Actions</span></th></tr></thead>
        <tbody>{subs.map((s) => {
          const d = draft[s.id] ?? { score: s.score != null ? String(s.score) : "", feedback: s.feedback ?? "" };
          const set = (k: "score" | "feedback", v: string) => setDraft({ ...draft, [s.id]: { ...d, [k]: v } });
          return (
            <tr key={s.id}>
              <td>{s.studentName}<div className="small muted">{s.studentNumber}</div></td>
              <td className="small">{fmtDateTime(s.submittedAt)} {s.late && <Badge value="Late" tone="warn" />}</td>
              <td className="small" style={{ maxWidth: 280 }}>{s.content}
                {s.fileName && <div><button className="link" onClick={() => api.download(`/submissions/${s.id}/download`, s.fileName!)}>Download {s.fileName}</button></div>}</td>
              <td style={{ minWidth: 90 }}><input type="number" min="0" max={assignment.maxPoints} value={d.score} onChange={(e) => set("score", e.target.value)}
                aria-label={`Score for ${s.studentName}, out of ${assignment.maxPoints}`} /></td>
              <td style={{ minWidth: 200 }}><textarea rows={2} value={d.feedback} onChange={(e) => set("feedback", e.target.value)} aria-label={`Feedback for ${s.studentName}`} /></td>
              <td><div className="cell-actions">
                <button className="small" onClick={() => draftFeedback(s)} disabled={drafting === s.id}>{drafting === s.id ? "Drafting…" : "AI draft"}<span className="sr-only"> feedback for {s.studentName}</span></button>
                <button className="primary small" onClick={() => save(s)} disabled={d.score === ""}>{s.gradedAt ? "Update" : "Save"}<span className="sr-only"> score for {s.studentName}</span></button>
              </div></td>
            </tr>);
        })}</tbody>
      </DataTable></>
  );
}

function Materials({ sectionId, staff }: { sectionId: number; staff: boolean }) {
  const [list, error, reload] = useLoad(() => api.get<Material[]>(`/sections/${sectionId}/materials`), [sectionId]);
  const [title, setTitle] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [err, setErr] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const upload = async (e: FormEvent) => {
    e.preventDefault(); setErr(null);
    const data = new FormData();
    data.append("title", title);
    if (file) data.append("file", file);
    try { await api.post(`/sections/${sectionId}/materials`, data); setDone(`Uploaded ${title}.`); setTitle(""); setFile(null); (e.target as HTMLFormElement).reset(); reload(); } catch (x) { setErr(x); }
  };
  const remove = async (m: Material) => {
    if (!confirm(`Delete “${m.title}”? Students will no longer see it.`)) return;
    await api.del(`/materials/${m.id}`); setDone(`Deleted ${m.title}.`); reload();
  };
  return (
    <div className="stack">
      <ErrorBox error={error ?? err} /><Notice>{done}</Notice>
      {staff && (
        <form className="card" onSubmit={upload} aria-labelledby="upload-title">
          <h2 id="upload-title">Upload a document</h2>
          <div className="toolbar" style={{ marginBottom: 0 }}>
            <label>Title<input value={title} onChange={(e) => setTitle(e.target.value)} required /></label>
            <label>File<input type="file" onChange={(e) => setFile(e.target.files?.[0] ?? null)} /></label>
            <button className="primary">Upload</button>
          </div>
        </form>)}
      <div className="card">
        {!list ? <Loading /> : !list.length ? <Empty>No documents yet.</Empty> : (
          <ul className="list">{list.map((m) => (
            <li key={m.id} className="list-row">
              <div className="grow"><b>{m.title}</b><div className="small muted">{m.description} {m.fileName} · {fmtDateTime(m.uploadedAt)}</div></div>
              {m.fileName && <button className="small" onClick={() => api.download(`/materials/${m.id}/download`, m.fileName!)}>Download<span className="sr-only"> {m.title}</span></button>}
              {staff && <button className="danger small" onClick={() => remove(m)}>Delete<span className="sr-only"> {m.title}</span></button>}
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
  const pending = Object.values(grades).filter(Boolean).length;
  const post = async () => {
    const entries = Object.entries(grades).filter(([, g]) => g).map(([enrollmentId, grade]) => ({ enrollmentId: Number(enrollmentId), grade }));
    if (!entries.length) return;
    if (!confirm(`Post ${entries.length} final grade(s)? Students are notified and their academic standing is re-evaluated.`)) return;
    setErr(null);
    try { await api.post("/grades", { grades: entries }); setGrades({}); setOk(`${entries.length} grade(s) posted.`); reload(); } catch (x) { setErr(x); }
  };
  return (
    <div className="card">
      <ErrorBox error={error ?? err} /><Notice>{ok}</Notice>
      {!roster ? <Loading /> : roster.length === 0 ? <Empty>No students yet.</Empty> : (
        <DataTable label="Class roster">
          <thead><tr><th>Student</th><th>Status</th><th>Final grade</th></tr></thead>
          <tbody>{roster.map((e) => (
            <tr key={e.id}>
              <td>{e.studentName}<div className="small muted">{e.studentNumber}</div></td>
              <td><Badge value={e.status} />{e.waitlistPosition && <span className="small muted"> #{e.waitlistPosition}</span>}</td>
              <td style={{ width: 170 }}>{e.status === "WAITLISTED" ? <span className="muted">Not applicable</span> : (
                <select value={grades[e.id] ?? e.grade ?? ""} onChange={(x) => setGrades({ ...grades, [e.id]: x.target.value })} aria-label={`Final grade for ${e.studentName}`}>
                  <option value="">No grade</option>{["A", "A-", "B+", "B", "B-", "C+", "C", "C-", "D", "F", "I"].map((g) => <option key={g}>{g}</option>)}
                </select>)}</td>
            </tr>))}
          </tbody>
        </DataTable>)}
      <div className="form-actions" style={{ marginTop: 14 }}>
        <button className="primary" onClick={post} disabled={!pending}>Post final grades{pending > 0 && ` (${pending})`}</button>
        <Link to="/messages" className="small">Message a student</Link></div>
    </div>
  );
}
