import { useEffect, useState, type FormEvent } from "react";
import { api, fmtDate, schedule, type Course, type Section, type Term, type User } from "../../api";
import { useLoad } from "../../hooks";
import { Badge, DataTable, ErrorBox, Loading, Notice, PageHead, SeatBar, TabPanel, Tabs } from "../../components/ui";
import Icon from "../../components/Icon";

export default function AdminCatalog() {
  const [tab, setTab] = useState("sections");
  return (
    <>
      <PageHead title="Catalogue & sections" subtitle="Courses, prerequisites, terms and class sections" />
      <Tabs id="cat" label="Catalogue" value={tab} onChange={setTab}
        tabs={[{ id: "sections", label: "Sections" }, { id: "courses", label: "Courses" }, { id: "terms", label: "Terms" }]} />
      <TabPanel id="cat" value={tab}>
        {tab === "sections" && <Sections />}
        {tab === "courses" && <Courses />}
        {tab === "terms" && <Terms />}
      </TabPanel>
    </>
  );
}

function Sections() {
  const [terms] = useLoad(() => api.get<Term[]>("/catalog/terms"));
  const [courses] = useLoad(() => api.get<Course[]>("/catalog/courses"));
  const [profs] = useLoad(() => api.get<User[]>("/auth/professors"));
  const [termId, setTermId] = useState<number | null>(null);
  useEffect(() => { if (terms && !termId) setTermId((terms.find((t) => t.current) ?? terms[0])?.id ?? null); }, [terms, termId]);
  const [list, , reload] = useLoad(() => termId ? api.get<Section[]>(`/catalog/terms/${termId}/sections`) : Promise.resolve(null), [termId]);
  const [editing, setEditing] = useState<Section | "new" | null>(null);
  const [done, setDone] = useState<string | null>(null);

  return (
    <div className="stack">
      <div className="toolbar" style={{ marginBottom: 0 }}>
        <label className="narrow">Term<select value={termId ?? ""} onChange={(e) => setTermId(Number(e.target.value))}>{terms?.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}</select></label>
        <button className="primary" onClick={() => setEditing("new")}><Icon name="plus" size={18} />New section</button>
      </div>
      <Notice>{done}</Notice>
      {editing && termId && <SectionForm key={editing === "new" ? "new" : editing.id} section={editing === "new" ? null : editing} termId={termId} courses={courses ?? []} profs={profs ?? []}
        onDone={(msg) => { setEditing(null); if (msg) { setDone(msg); reload(); } }} />}
      <section className="card" aria-label="Sections">{!list ? <Loading /> : (
        <DataTable label="Sections in this term">
          <thead><tr><th>Section</th><th>Instructor</th><th>Schedule</th><th>Seats</th><th>Waitlist</th><th>Status</th><th><span className="sr-only">Actions</span></th></tr></thead>
          <tbody>{list.map((s) => (
            <tr key={s.id}><td><b>{s.label}</b><div className="small muted">{s.courseTitle}</div></td><td>{s.instructorName ?? "TBA"}</td>
              <td className="small">{schedule(s) || "TBA"} · {s.room}</td>
              <td><SeatBar used={s.enrolled} capacity={s.capacity} /></td>
              <td className="small">{s.waitlisted}/{s.waitlistCapacity}</td><td><Badge value={s.status} /></td>
              <td><div className="cell-actions"><button className="small" onClick={() => setEditing(s)}>Edit<span className="sr-only"> {s.label}</span></button></div></td></tr>))}
          </tbody>
        </DataTable>)}
      </section>
    </div>
  );
}

function SectionForm({ section, termId, courses, profs, onDone }: { section: Section | null; termId: number; courses: Course[]; profs: User[]; onDone: (msg?: string) => void }) {
  const [f, setF] = useState({
    courseId: String(section?.courseId ?? ""), sectionCode: section?.sectionCode ?? "01", instructorId: String(section?.instructorId ?? ""),
    meetingDays: section?.meetingDays ?? "", startTime: section?.startTime?.slice(0, 5) ?? "", endTime: section?.endTime?.slice(0, 5) ?? "",
    room: section?.room ?? "", capacity: String(section?.capacity ?? 30), waitlistCapacity: String(section?.waitlistCapacity ?? 5), status: section?.status ?? "OPEN",
  });
  const [error, setError] = useState<unknown>(null);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const submit = async (e: FormEvent) => {
    e.preventDefault(); setError(null);
    const body = { ...f, termId, courseId: Number(f.courseId), instructorId: f.instructorId ? Number(f.instructorId) : null,
      meetingDays: f.meetingDays.toUpperCase() || null, startTime: f.startTime || null, endTime: f.endTime || null,
      capacity: Number(f.capacity), waitlistCapacity: Number(f.waitlistCapacity) };
    try {
      if (section) await api.put(`/admin/sections/${section.id}`, body); else await api.post("/admin/sections", body);
      onDone(section ? `Saved ${section.label}.` : "Section created.");
    } catch (err) { setError(err); }
  };
  return (
    <form className="card" onSubmit={submit} aria-labelledby="sec-form">
      <h2 id="sec-form">{section ? `Edit ${section.label}` : "New section"}</h2><ErrorBox error={error} />
      <div className="grid g4 form-grid">
        <label>Course<select value={f.courseId} onChange={set("courseId")} required autoFocus><option value="">Choose…</option>{courses.map((c) => <option key={c.id} value={c.id}>{c.code} {c.title}</option>)}</select></label>
        <label>Section code<input value={f.sectionCode} onChange={set("sectionCode")} required /></label>
        <label>Instructor<select value={f.instructorId} onChange={set("instructorId")}><option value="">TBA</option>{profs.map((p) => <option key={p.id} value={p.id}>{p.fullName}</option>)}</select></label>
        <label>Status<select value={f.status} onChange={set("status")}>{["OPEN", "CLOSED", "CANCELLED"].map((s) => <option key={s} value={s}>{s[0] + s.slice(1).toLowerCase()}</option>)}</select></label>
        <label>Meeting days<input value={f.meetingDays} onChange={set("meetingDays")} placeholder="e.g. MW" aria-describedby="days-hint" pattern="[MTWRFSUmtwrfsu]*" />
          <span className="hint" id="days-hint">M T W R(Thu) F S U(Sun)</span></label>
        <label>Start time<input type="time" value={f.startTime} onChange={set("startTime")} /></label>
        <label>End time<input type="time" value={f.endTime} onChange={set("endTime")} /></label>
        <label>Room<input value={f.room} onChange={set("room")} /></label>
        <label>Capacity<input type="number" min="1" value={f.capacity} onChange={set("capacity")} /></label>
        <label>Waitlist capacity<input type="number" min="0" value={f.waitlistCapacity} onChange={set("waitlistCapacity")} /></label>
      </div>
      <p className="small muted">Raising capacity promotes waitlisted students automatically.</p>
      <div className="form-actions"><button className="primary">Save section</button><button type="button" onClick={() => onDone()}>Cancel</button></div>
    </form>
  );
}

function Courses() {
  const [list, , reload] = useLoad(() => api.get<Course[]>("/catalog/courses"));
  const [f, setF] = useState({ code: "", title: "", department: "", units: "3", description: "", prereq: "", minGrade: "C" });
  const [error, setError] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const submit = async (e: FormEvent) => {
    e.preventDefault(); setError(null);
    try {
      await api.post("/admin/courses", { code: f.code, title: f.title, department: f.department, units: Number(f.units), description: f.description,
        active: true, prerequisites: f.prereq ? [{ courseId: Number(f.prereq), minGrade: f.minGrade }] : [] });
      setDone(`Added ${f.code}.`); setF({ ...f, code: "", title: "", description: "" }); reload();
    } catch (err) { setError(err); }
  };
  return (
    <div className="stack">
      <details className="card">
        <summary><h2 style={{ display: "inline", margin: 0 }}>Add a course</h2></summary>
        <form onSubmit={submit} style={{ marginTop: 14 }}>
          <ErrorBox error={error} />
          <div className="grid g4 form-grid">
            <label>Code<input value={f.code} onChange={(e) => setF({ ...f, code: e.target.value })} required /></label>
            <label>Title<input value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} required /></label>
            <label>Department<input value={f.department} onChange={(e) => setF({ ...f, department: e.target.value })} required /></label>
            <label>Units<input type="number" min="1" max="6" value={f.units} onChange={(e) => setF({ ...f, units: e.target.value })} /></label>
            <label>Prerequisite<select value={f.prereq} onChange={(e) => setF({ ...f, prereq: e.target.value })}><option value="">None</option>{list?.map((c) => <option key={c.id} value={c.id}>{c.code}</option>)}</select></label>
            <label>Minimum grade<select value={f.minGrade} onChange={(e) => setF({ ...f, minGrade: e.target.value })}>{["A", "B", "C", "D"].map((g) => <option key={g}>{g}</option>)}</select></label>
            <label className="span2">Description<input value={f.description} onChange={(e) => setF({ ...f, description: e.target.value })} /></label>
          </div>
          <button className="primary">Add course</button>
        </form>
      </details>
      <Notice>{done}</Notice>
      <section className="card" aria-label="Courses">{!list ? <Loading /> : (
        <DataTable label="Course catalogue">
          <thead><tr><th>Code</th><th>Title</th><th>Department</th><th className="num">Units</th><th>Prerequisites</th></tr></thead>
          <tbody>{list.map((c) => (
            <tr key={c.id}><td><b>{c.code}</b></td><td>{c.title}<div className="small muted">{c.description}</div></td><td>{c.department}</td><td className="num">{c.units}</td>
              <td className="small">{c.prerequisites.map((p) => `${p.code} (min ${p.minGrade})`).join(", ") || "None"}</td></tr>))}
          </tbody>
        </DataTable>)}
      </section>
    </div>
  );
}

function Terms() {
  const [terms] = useLoad(() => api.get<Term[]>("/catalog/terms"));
  return (
    <section className="card" aria-label="Terms">{!terms ? <Loading /> : (
      <DataTable label="Academic terms">
        <thead><tr><th>Term</th><th>Dates</th><th>Enrollment window</th><th>Drop deadline</th><th>State</th></tr></thead>
        <tbody>{terms.map((t) => (
          <tr key={t.id}><td><b>{t.name}</b> <span className="muted small">{t.code}</span></td><td>{fmtDate(t.startDate)} – {fmtDate(t.endDate)}</td>
            <td>{fmtDate(t.enrollmentOpen)} – {fmtDate(t.enrollmentClose)}</td><td>{fmtDate(t.dropDeadline)}</td>
            <td><span className="row" style={{ gap: 6 }}>{t.current && <Badge value="In session" tone="ok" />}{t.enrollmentOpenNow && <Badge value="Enrollment open" />}</span></td></tr>))}
        </tbody>
      </DataTable>)}
    </section>
  );
}
