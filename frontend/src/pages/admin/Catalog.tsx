import { useEffect, useState, type FormEvent } from "react";
import { api, fmtDate, schedule, type Course, type Section, type Term, type User } from "../../api";
import { useLoad } from "../../hooks";
import { Badge, ErrorBox, SeatBar } from "../../components/ui";

export default function AdminCatalog() {
  const [tab, setTab] = useState("sections");
  return (
    <>
      <div className="pagehead"><h1>Catalogue & sections</h1></div>
      <div className="tabs">{["sections", "courses", "terms"].map((t) =>
        <button key={t} className={tab === t ? "on" : ""} onClick={() => setTab(t)}>{t[0].toUpperCase() + t.slice(1)}</button>)}</div>
      {tab === "sections" && <Sections />}
      {tab === "courses" && <Courses />}
      {tab === "terms" && <Terms />}
    </>
  );
}

function Sections() {
  const [terms] = useLoad(() => api.get<Term[]>("/catalog/terms"));
  const [courses] = useLoad(() => api.get<Course[]>("/catalog/courses"));
  const [profs] = useLoad(() => api.get<User[]>("/auth/professors"));
  const [termId, setTermId] = useState<number | null>(null);
  useEffect(() => { if (terms && !termId) setTermId((terms.find((t) => t.current) ?? terms[0])?.id ?? null); }, [terms, termId]);
  const [list, , reload] = useLoad(() => termId ? api.get<Section[]>(`/catalog/terms/${termId}/sections`) : Promise.resolve([]), [termId]);
  const [editing, setEditing] = useState<Section | "new" | null>(null);

  return (
    <div className="stack">
      <div className="row">
        <select style={{ width: 200 }} value={termId ?? ""} onChange={(e) => setTermId(Number(e.target.value))}>{terms?.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}</select>
        <button className="primary" onClick={() => setEditing("new")}>+ New section</button>
      </div>
      {editing && termId && <SectionForm section={editing === "new" ? null : editing} termId={termId} courses={courses ?? []} profs={profs ?? []}
        onDone={() => { setEditing(null); reload(); }} />}
      <div className="card"><table>
        <thead><tr><th>Section</th><th>Instructor</th><th>Schedule</th><th>Seats</th><th>Waitlist</th><th>Status</th><th /></tr></thead>
        <tbody>{list?.map((s) => (
          <tr key={s.id}><td><b>{s.label}</b><div className="small muted">{s.courseTitle}</div></td><td>{s.instructorName ?? "TBA"}</td>
            <td className="small">{schedule(s)} · {s.room}</td>
            <td><div className="row"><SeatBar used={s.enrolled} capacity={s.capacity} /><span className="small">{s.enrolled}/{s.capacity}</span></div></td>
            <td className="small">{s.waitlisted}/{s.waitlistCapacity}</td><td><Badge value={s.status} /></td>
            <td><button onClick={() => setEditing(s)}>Edit</button></td></tr>))}
        </tbody></table></div>
    </div>
  );
}

function SectionForm({ section, termId, courses, profs, onDone }: { section: Section | null; termId: number; courses: Course[]; profs: User[]; onDone: () => void }) {
  const [f, setF] = useState({
    courseId: String(section?.courseId ?? ""), sectionCode: section?.sectionCode ?? "01", instructorId: String(section?.instructorId ?? ""),
    meetingDays: section?.meetingDays ?? "", startTime: section?.startTime?.slice(0, 5) ?? "", endTime: section?.endTime?.slice(0, 5) ?? "",
    room: section?.room ?? "", capacity: String(section?.capacity ?? 30), waitlistCapacity: String(section?.waitlistCapacity ?? 5), status: section?.status ?? "OPEN",
  });
  const [error, setError] = useState<unknown>(null);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const body = { ...f, termId, courseId: Number(f.courseId), instructorId: f.instructorId ? Number(f.instructorId) : null,
      meetingDays: f.meetingDays.toUpperCase() || null, startTime: f.startTime || null, endTime: f.endTime || null,
      capacity: Number(f.capacity), waitlistCapacity: Number(f.waitlistCapacity) };
    try { section ? await api.put(`/admin/sections/${section.id}`, body) : await api.post("/admin/sections", body); onDone(); } catch (err) { setError(err); }
  };
  return (
    <form className="card" onSubmit={submit}>
      <h2>{section ? `Edit ${section.label}` : "New section"}</h2><ErrorBox error={error} />
      <div className="grid g4">
        <label>Course<select value={f.courseId} onChange={set("courseId")} required><option value="">—</option>{courses.map((c) => <option key={c.id} value={c.id}>{c.code} {c.title}</option>)}</select></label>
        <label>Section<input value={f.sectionCode} onChange={set("sectionCode")} required /></label>
        <label>Instructor<select value={f.instructorId} onChange={set("instructorId")}><option value="">TBA</option>{profs.map((p) => <option key={p.id} value={p.id}>{p.fullName}</option>)}</select></label>
        <label>Status<select value={f.status} onChange={set("status")}>{["OPEN", "CLOSED", "CANCELLED"].map((s) => <option key={s}>{s}</option>)}</select></label>
        <label>Days (MTWRFSU)<input value={f.meetingDays} onChange={set("meetingDays")} placeholder="MW" /></label>
        <label>Start<input type="time" value={f.startTime} onChange={set("startTime")} /></label>
        <label>End<input type="time" value={f.endTime} onChange={set("endTime")} /></label>
        <label>Room<input value={f.room} onChange={set("room")} /></label>
        <label>Capacity<input type="number" min="1" value={f.capacity} onChange={set("capacity")} /></label>
        <label>Waitlist capacity<input type="number" min="0" value={f.waitlistCapacity} onChange={set("waitlistCapacity")} /></label>
      </div>
      <p className="small muted">Raising capacity promotes waitlisted students automatically.</p>
      <div className="row"><button className="primary">Save</button><button type="button" onClick={onDone}>Cancel</button></div>
    </form>
  );
}

function Courses() {
  const [list, , reload] = useLoad(() => api.get<Course[]>("/catalog/courses"));
  const [f, setF] = useState({ code: "", title: "", department: "", units: "3", description: "", prereq: "", minGrade: "C" });
  const [error, setError] = useState<unknown>(null);
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    try {
      await api.post("/admin/courses", { code: f.code, title: f.title, department: f.department, units: Number(f.units), description: f.description,
        active: true, prerequisites: f.prereq ? [{ courseId: Number(f.prereq), minGrade: f.minGrade }] : [] });
      setF({ ...f, code: "", title: "", description: "" }); reload();
    } catch (err) { setError(err); }
  };
  return (
    <div className="stack">
      <form className="card" onSubmit={submit}>
        <h2>New course</h2><ErrorBox error={error} />
        <div className="grid g4">
          <label>Code<input value={f.code} onChange={(e) => setF({ ...f, code: e.target.value })} required /></label>
          <label>Title<input value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} required /></label>
          <label>Department<input value={f.department} onChange={(e) => setF({ ...f, department: e.target.value })} required /></label>
          <label>Units<input type="number" min="1" max="6" value={f.units} onChange={(e) => setF({ ...f, units: e.target.value })} /></label>
          <label>Prerequisite<select value={f.prereq} onChange={(e) => setF({ ...f, prereq: e.target.value })}><option value="">None</option>{list?.map((c) => <option key={c.id} value={c.id}>{c.code}</option>)}</select></label>
          <label>Minimum grade<select value={f.minGrade} onChange={(e) => setF({ ...f, minGrade: e.target.value })}>{["A", "B", "C", "D"].map((g) => <option key={g}>{g}</option>)}</select></label>
          <label style={{ gridColumn: "span 2" }}>Description<input value={f.description} onChange={(e) => setF({ ...f, description: e.target.value })} /></label>
        </div>
        <button className="primary">Add course</button>
      </form>
      <div className="card"><table>
        <thead><tr><th>Code</th><th>Title</th><th>Department</th><th className="num">Units</th><th>Prerequisites</th></tr></thead>
        <tbody>{list?.map((c) => (
          <tr key={c.id}><td><b>{c.code}</b></td><td>{c.title}<div className="small muted">{c.description}</div></td><td>{c.department}</td><td className="num">{c.units}</td>
            <td className="small">{c.prerequisites.map((p) => `${p.code} ≥ ${p.minGrade}`).join(", ") || "—"}</td></tr>))}
        </tbody></table></div>
    </div>
  );
}

function Terms() {
  const [terms] = useLoad(() => api.get<Term[]>("/catalog/terms"));
  return (
    <div className="card"><table>
      <thead><tr><th>Term</th><th>Dates</th><th>Enrollment window</th><th>Drop deadline</th><th /></tr></thead>
      <tbody>{terms?.map((t) => (
        <tr key={t.id}><td><b>{t.name}</b> <span className="muted small">{t.code}</span></td><td>{fmtDate(t.startDate)} – {fmtDate(t.endDate)}</td>
          <td>{fmtDate(t.enrollmentOpen)} – {fmtDate(t.enrollmentClose)}</td><td>{fmtDate(t.dropDeadline)}</td>
          <td>{t.current && <Badge value="IN SESSION" tone="ok" />} {t.enrollmentOpenNow && <Badge value="ENROLLMENT OPEN" />}</td></tr>))}
      </tbody></table></div>
  );
}
