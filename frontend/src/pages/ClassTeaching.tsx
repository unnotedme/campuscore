import { useState, type FormEvent } from "react";
import { api, fmtDateTime, type CategoryScore } from "../api";
import { useLoad } from "../hooks";
import { Badge, DataTable, Empty, ErrorBox, Loading, Notice } from "../components/ui";

interface Category { id?: number; name: string; weight: number; assignments?: number }
interface Column { assignmentId: number; title: string; categoryId?: number; maxPoints: number; dueAt: string }
interface Row { enrollmentId: number; studentId: number; studentName: string; studentNumber: string; finalGrade?: string; scores: Record<string, number>; categories: CategoryScore[]; percent?: number; suggestedGrade?: string; attendanceRate?: number }
interface Gradebook { sectionId: number; section: string; categories: Category[]; columns: Column[]; rows: Row[] }
const pct = (n?: number | null) => (n == null ? "—" : `${Number(n).toFixed(1)}%`);
const LETTERS = ["A", "A-", "B+", "B", "B-", "C+", "C", "C-", "D+", "D", "F", "W", "I"];

/** GBK-01…03 and GCR-01: weighted categories, the computed standing per student, and grade-change requests. */
export function GradebookTab({ sectionId }: { sectionId: number }) {
  const [gb, error, reload] = useLoad(() => api.get<Gradebook>(`/sections/${sectionId}/gradebook`), [sectionId]);
  const [editing, setEditing] = useState(false);
  const [change, setChange] = useState<Row | null>(null);
  if (error) return <ErrorBox error={error} />;
  if (!gb) return <Loading />;
  return (
    <div className="stack">
      <section className="card" aria-labelledby="cat-h">
        <div className="card-head"><h2 id="cat-h">Weighting</h2>
          <button className="small" onClick={() => setEditing(!editing)} aria-expanded={editing}>{editing ? "Close" : "Edit categories"}</button></div>
        {gb.categories.length === 0 ? <p className="muted" style={{ margin: 0 }}>No categories: every assignment counts by points.</p>
          : <p style={{ margin: 0 }}>{gb.categories.map((c) => `${c.name} ${Number(c.weight)}%`).join(" · ")}</p>}
        {editing && <CategoryEditor sectionId={sectionId} initial={gb.categories} columns={gb.columns} onSaved={() => { setEditing(false); reload(); }} />}
      </section>
      <section className="card" aria-labelledby="gb-h">
        <h2 id="gb-h">Standing</h2>
        {!gb.rows.length ? <Empty>No students enrolled.</Empty> : (
          <DataTable label="Gradebook">
            <thead><tr><th>Student</th>{gb.categories.map((c) => <th key={c.id} className="num">{c.name}</th>)}<th className="num">Overall</th><th>Suggested</th><th className="num">Attendance</th><th>Final</th><th><span className="sr-only">Actions</span></th></tr></thead>
            <tbody>{gb.rows.map((r) => (
              <tr key={r.enrollmentId}><td>{r.studentName}<div className="small muted">{r.studentNumber}</div></td>
                {gb.categories.map((c) => <td key={c.id} className="num">{pct(r.categories.find((x) => x.categoryId === c.id)?.percent)}</td>)}
                <td className="num"><b>{pct(r.percent)}</b></td><td>{r.suggestedGrade ?? "—"}</td>
                <td className="num">{r.attendanceRate != null ? pct(r.attendanceRate) : "—"}</td>
                <td>{r.finalGrade ? <b>{r.finalGrade}</b> : <span className="muted">—</span>}</td>
                <td>{r.finalGrade && <button className="small" onClick={() => setChange(r)}>Request change<span className="sr-only"> for {r.studentName}</span></button>}</td>
              </tr>))}
            </tbody>
          </DataTable>)}
        <p className="small muted">Suggested letters use the standard cut-offs (A ≥ 93, A- ≥ 90 … D ≥ 60). Missing work after its due date counts as zero. Post final grades from the Roster & grades tab.</p>
      </section>
      {change && <GradeChangeForm row={change} onClose={() => setChange(null)} />}
    </div>
  );
}

function CategoryEditor({ sectionId, initial, columns, onSaved }: { sectionId: number; initial: Category[]; columns: Column[]; onSaved: () => void }) {
  const [cats, setCats] = useState<Category[]>(initial.length ? initial.map((c) => ({ ...c, weight: Number(c.weight) })) : [{ name: "Homework", weight: 40 }, { name: "Exams", weight: 60 }]);
  const [error, setError] = useState<unknown>(null);
  const total = cats.reduce((s, c) => s + (Number(c.weight) || 0), 0);
  const save = async (e: FormEvent) => {
    e.preventDefault(); setError(null);
    try { await api.put(`/sections/${sectionId}/categories`, cats.map((c) => ({ id: c.id ?? null, name: c.name, weight: Number(c.weight) }))); onSaved(); } catch (x) { setError(x); }
  };
  const assign = async (assignmentId: number, categoryId: string) => {
    try { await api.put(`/assignments/${assignmentId}/category`, { categoryId: categoryId ? Number(categoryId) : null }); } catch (x) { setError(x); }
  };
  return (
    <form onSubmit={save} className="stack" style={{ marginTop: 12 }}>
      <ErrorBox error={error} />
      {cats.map((c, i) => (
        <div className="toolbar" key={i} style={{ marginBottom: 0 }}>
          <label>Category name<input value={c.name} onChange={(e) => setCats(cats.map((x, j) => (j === i ? { ...x, name: e.target.value } : x)))} required /></label>
          <label className="narrow">Weight (%)<input type="number" min="0" max="100" step="0.5" value={c.weight}
            onChange={(e) => setCats(cats.map((x, j) => (j === i ? { ...x, weight: Number(e.target.value) } : x)))} required /></label>
          <button type="button" className="small" onClick={() => setCats(cats.filter((_, j) => j !== i))}>Remove<span className="sr-only"> {c.name}</span></button>
        </div>))}
      <div className="row">
        <button type="button" className="small" onClick={() => setCats([...cats, { name: "", weight: 0 }])}>Add category</button>
        <span className={total > 100 ? "warn-text" : "muted"} role="status">Total {total}%{total > 100 && " — must not exceed 100%"}</span>
        <button className="primary" disabled={total > 100}>Save categories</button>
      </div>
      {initial.length > 0 && columns.length > 0 && (
        <fieldset style={{ border: 0, padding: 0, margin: 0 }}>
          <legend style={{ fontWeight: 600, marginBottom: 6 }}>Assignment categories</legend>
          {columns.map((col) => (
            <label key={col.assignmentId} className="row" style={{ fontWeight: 500 }}>
              <span className="grow">{col.title}</span>
              <select className="w-auto" defaultValue={col.categoryId ?? ""} onChange={(e) => assign(col.assignmentId, e.target.value)}>
                <option value="">Other</option>{initial.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
              </select></label>))}
        </fieldset>)}
    </form>
  );
}

function GradeChangeForm({ row, onClose }: { row: Row; onClose: () => void }) {
  const [grade, setGrade] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const submit = async (e: FormEvent) => {
    e.preventDefault(); setError(null);
    try { await api.post("/grade-changes", { enrollmentId: row.enrollmentId, newGrade: grade, reason }); setDone("Request sent to the registrar."); } catch (x) { setError(x); }
  };
  return (
    <form className="card stack" onSubmit={submit} aria-labelledby="gcr-title">
      <div className="card-head"><h2 id="gcr-title">Grade change for {row.studentName}</h2><button type="button" className="small" onClick={onClose}>Close</button></div>
      <p className="small muted" style={{ margin: 0 }}>Current grade <b>{row.finalGrade}</b>. Grades for a term that has ended change only with the registrar’s approval.</p>
      <ErrorBox error={error} /><Notice>{done}</Notice>
      <div className="grid g2">
        <label>New grade<select value={grade} onChange={(e) => setGrade(e.target.value)} required>
          <option value="">Choose…</option>{LETTERS.filter((l) => l !== row.finalGrade).map((l) => <option key={l}>{l}</option>)}</select></label>
      </div>
      <label>Reason<textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} required minLength={10} /></label>
      <div className="form-actions"><button className="primary" disabled={!!done}>Send request</button></div>
    </form>
  );
}

interface Sheet { sectionId: number; date: string; recorded: boolean; entries: { studentId: number; studentName: string; status?: string }[] }
interface Summary { studentId: number; studentName: string; sessions: number; attended: number; rate?: number; atRisk: boolean }
const STATUSES = ["PRESENT", "LATE", "ABSENT", "EXCUSED"];

/** ATT-01/02: one sheet per class date; the summary flags students under the attendance threshold. */
export function AttendanceTab({ sectionId }: { sectionId: number }) {
  const today = new Date().toLocaleDateString("en-CA");
  const [date, setDate] = useState(today);
  const [sheet, error, , setSheet] = useLoad(() => api.get<Sheet>(`/sections/${sectionId}/attendance?date=${date}`), [sectionId, date]);
  const [summary, , reloadSummary] = useLoad(() => api.get<Summary[]>(`/sections/${sectionId}/attendance/summary`), [sectionId]);
  const [err, setErr] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const set = (studentId: number, status: string) =>
    sheet && setSheet({ ...sheet, entries: sheet.entries.map((e) => (e.studentId === studentId ? { ...e, status } : e)) });
  const save = async (e: FormEvent) => {
    e.preventDefault(); setErr(null); setDone(null);
    try {
      setSheet(await api.put<Sheet>(`/sections/${sectionId}/attendance?date=${date}`, sheet!.entries.map((x) => ({ studentId: x.studentId, studentName: x.studentName, status: x.status ?? "PRESENT" }))));
      setDone(`Attendance saved for ${date}.`); reloadSummary();
    } catch (x) { setErr(x); }
  };
  return (
    <div className="stack">
      <form className="card stack" onSubmit={save} aria-labelledby="att-h">
        <div className="card-head"><h2 id="att-h">Take attendance</h2>
          <label className="row" style={{ margin: 0 }}>Date<input type="date" className="w-auto" max={today} value={date} onChange={(e) => setDate(e.target.value)} /></label></div>
        <ErrorBox error={err ?? error} /><Notice>{done}</Notice>
        {!sheet ? <Loading /> : !sheet.entries.length ? <Empty>No students enrolled.</Empty> : (
          <>
            {sheet.recorded && <p className="small muted" style={{ margin: 0 }}>Already recorded for this date; saving replaces it.</p>}
            <DataTable label={`Attendance for ${date}`}>
              <thead><tr><th>Student</th><th>Status</th></tr></thead>
              <tbody>{sheet.entries.map((e) => (
                <tr key={e.studentId}><td>{e.studentName}</td>
                  <td><fieldset className="rating" style={{ margin: 0 }}><legend className="sr-only">{e.studentName}</legend>
                    {STATUSES.map((s) => <label key={s}><input type="radio" name={`att-${e.studentId}`} checked={(e.status ?? "PRESENT") === s} onChange={() => set(e.studentId, s)} />{s[0] + s.slice(1).toLowerCase()}</label>)}
                  </fieldset></td></tr>))}
              </tbody>
            </DataTable>
            <div className="form-actions"><button className="primary">Save attendance</button></div>
          </>)}
      </form>
      <section className="card" aria-labelledby="att-sum">
        <h2 id="att-sum">Attendance so far</h2>
        {!summary ? <Loading /> : !summary.length ? <Empty>Nothing recorded yet.</Empty> : (
          <DataTable label="Attendance summary">
            <thead><tr><th>Student</th><th className="num">Sessions</th><th className="num">Attended</th><th className="num">Rate</th><th><span className="sr-only">Flag</span></th></tr></thead>
            <tbody>{summary.map((s) => (
              <tr key={s.studentId}><td>{s.studentName}</td><td className="num">{s.sessions}</td><td className="num">{s.attended}</td><td className="num">{pct(s.rate)}</td>
                <td>{s.atRisk && <Badge value="Below threshold" tone="bad" />}</td></tr>))}
            </tbody>
          </DataTable>)}
      </section>
    </div>
  );
}

interface Announcement { id: number; title: string; body: string; author: string; createdAt: string }

/** ANN-01: staff post; every enrolled student is notified. */
export function AnnouncementsTab({ sectionId, staff }: { sectionId: number; staff: boolean }) {
  const [list, error, reload] = useLoad(() => api.get<Announcement[]>(`/sections/${sectionId}/announcements`), [sectionId]);
  const [f, setF] = useState({ title: "", body: "" });
  const [err, setErr] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const post = async (e: FormEvent) => {
    e.preventDefault(); setErr(null); setDone(null);
    try { await api.post(`/sections/${sectionId}/announcements`, f); setF({ title: "", body: "" }); setDone("Posted. Students have been notified."); reload(); } catch (x) { setErr(x); }
  };
  return (
    <div className="stack">
      {staff && (
        <form className="card stack" onSubmit={post} aria-labelledby="ann-new">
          <h2 id="ann-new">New announcement</h2>
          <ErrorBox error={err} /><Notice>{done}</Notice>
          <label>Title<input value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} required maxLength={200} /></label>
          <label>Message<textarea rows={4} value={f.body} onChange={(e) => setF({ ...f, body: e.target.value })} required maxLength={5000} /></label>
          <div className="form-actions"><button className="primary">Post to class</button></div>
        </form>)}
      <section className="card" aria-labelledby="ann-list">
        <h2 id="ann-list">{staff ? "Posted" : "Announcements"}</h2>
        <ErrorBox error={error} />
        {!list ? <Loading /> : !list.length ? <Empty>No announcements yet.</Empty> : (
          <ul className="list">{list.map((a) => (
            <li key={a.id} className="list-row"><div className="grow">
              <h3 style={{ margin: 0 }}>{a.title}</h3>
              <div className="small muted">{a.author} · {fmtDateTime(a.createdAt)}</div>
              <p style={{ whiteSpace: "pre-wrap", margin: "6px 0 0" }}>{a.body}</p></div>
              {staff && <button className="small" onClick={async () => { if (confirm("Delete this announcement?")) { await api.del(`/announcements/${a.id}`); reload(); } }}>
                Delete<span className="sr-only"> {a.title}</span></button>}
            </li>))}
          </ul>)}
      </section>
    </div>
  );
}

interface EvalResults { responses: number; enrolled: number; visible: boolean; avgCourse?: number; avgInstructor?: number; avgWorkload?: number; comments: string[]; note?: string }

export function EvaluationResultsTab({ sectionId }: { sectionId: number }) {
  const [r, error] = useLoad(() => api.get<EvalResults>(`/sections/${sectionId}/evaluation-results`), [sectionId]);
  if (error) return <ErrorBox error={error} />;
  if (!r) return <Loading />;
  return (
    <section className="card" aria-labelledby="evr-h">
      <h2 id="evr-h">Course evaluation results</h2>
      <p className="muted" style={{ marginTop: 0 }}>{r.responses} of {r.enrolled} students answered.</p>
      {!r.visible ? <Empty>{r.note ?? "Results appear once at least 3 students have answered, so no one can be identified."}</Empty> : (
        <>
          <div className="grid g3">
            <div className="stat"><div className="label">Course (1–5)</div><div className="value">{Number(r.avgCourse).toFixed(2)}</div></div>
            <div className="stat"><div className="label">Instructor (1–5)</div><div className="value">{Number(r.avgInstructor).toFixed(2)}</div></div>
            <div className="stat"><div className="label">Workload (1 light – 5 heavy)</div><div className="value">{Number(r.avgWorkload).toFixed(2)}</div></div>
          </div>
          {r.comments.length > 0 && <><h3 style={{ marginTop: 16 }}>Comments</h3><ul>{r.comments.map((c, i) => <li key={i}>{c}</li>)}</ul></>}
        </>)}
    </section>
  );
}

interface MyStanding { categories: CategoryScore[]; percent?: number; suggestedGrade?: string; attendanceRate?: number }

/** GBK-02 for students: their running standing in this class. */
export function MyGradeTab({ sectionId }: { sectionId: number }) {
  const [s, error] = useLoad(() => api.get<MyStanding>(`/sections/${sectionId}/my-grade`), [sectionId]);
  if (error) return <ErrorBox error={error} />;
  if (!s) return <Loading />;
  return (
    <section className="card" aria-labelledby="mg-h">
      <h2 id="mg-h">My standing</h2>
      <div className="grid g3">
        <div className="stat"><div className="label">Current score</div><div className="value">{pct(s.percent)}</div></div>
        <div className="stat"><div className="label">Would be</div><div className="value">{s.suggestedGrade ?? "—"}</div></div>
        <div className="stat"><div className="label">Attendance</div><div className="value">{pct(s.attendanceRate)}</div></div>
      </div>
      {s.categories.length > 0 && (
        <DataTable label="Score by category">
          <thead><tr><th>Category</th><th className="num">Weight</th><th className="num">Points</th><th className="num">Score</th></tr></thead>
          <tbody>{s.categories.map((c) => (
            <tr key={c.name}><td>{c.name}</td><td className="num">{Number(c.weight)}%</td><td className="num">{Number(c.earned)} / {Number(c.possible)}</td><td className="num">{pct(c.percent)}</td></tr>))}
          </tbody>
        </DataTable>)}
      <p className="small muted">An estimate from graded work so far; your instructor posts the final grade.</p>
    </section>
  );
}
