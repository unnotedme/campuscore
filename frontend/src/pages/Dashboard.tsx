import { Link } from "react-router-dom";
import { api, fmtDateTime, relativeDue, schedule, type Enrollment, type Notification, type Section, type Student } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { Badge, Empty, SeatBar } from "../components/ui";

interface CalItem { id: string; title: string; start: string; kind: string; detail?: string; link?: string; sectionId?: number }

const in14Days = () => {
  const from = new Date(); const to = new Date(Date.now() + 14 * 86_400_000);
  return `/calendar?from=${from.toISOString()}&to=${to.toISOString()}`;
};

function Upcoming({ items }: { items: CalItem[] | null }) {
  const due = items?.filter((i) => i.kind === "DEADLINE" || i.kind === "EXAM") ?? [];
  return (
    <div className="card">
      <h2>Due in the next 14 days</h2>
      {due.length === 0 ? <Empty>Nothing due. 🎉</Empty> : (
        <ul className="list">{due.map((i) => (
          <li key={i.id} className="row">
            <div className="grow"><Link to={i.link ?? "#"}>{i.title}</Link><div className="small muted">{fmtDateTime(i.start)} · {relativeDue(i.start)}</div></div>
            <Badge value={i.detail ?? ""} tone={i.detail === "Submitted" ? "ok" : i.detail === "Not submitted" ? "warn" : "grey"} />
          </li>))}
        </ul>)}
    </div>
  );
}

function Recent() {
  const [notes] = useLoad(() => api.get<Notification[]>("/notifications"));
  return (
    <div className="card">
      <h2>Recent activity</h2>
      {!notes?.length ? <Empty>No notifications yet.</Empty> : (
        <ul className="list">{notes.slice(0, 6).map((n) => (
          <li key={n.id}><Link to={n.link ?? "/notifications"}><b style={{ fontWeight: n.readAt ? 400 : 650 }}>{n.title}</b></Link>
            <div className="small muted">{n.body} · {fmtDateTime(n.createdAt)}</div></li>))}
        </ul>)}
    </div>
  );
}

function StudentDashboard() {
  const [me] = useLoad(() => api.get<Student>("/students/me"));
  const [seats] = useLoad(() => api.get<Enrollment[]>("/enrollments"));
  const [cal] = useLoad(() => api.get<CalItem[]>(in14Days()));
  const live = seats?.filter((s) => s.status === "ENROLLED" || s.status === "WAITLISTED") ?? [];
  const units = live.filter((s) => s.status === "ENROLLED").reduce((a, s) => a + s.units, 0);
  return (
    <div className="stack">
      <div className="grid g4">
        <div className="card stat"><div className="label">Status</div><div className="value"><Badge value={me?.status ?? "…"} /></div></div>
        <div className="card stat"><div className="label">Cumulative GPA</div><div className="value">{me?.gpa?.toFixed(2) ?? "—"}</div></div>
        <div className="card stat"><div className="label">Units earned</div><div className="value">{me?.unitsEarned ?? 0}</div></div>
        <div className="card stat"><div className="label">Units this term</div><div className="value">{units}</div></div>
      </div>
      {me?.status === "PROBATION" && <div className="alert bad">You are on academic probation: your unit limit is reduced. Talk to your advisor, or ask the AI assistant to help you plan.</div>}
      {me?.status === "APPLICANT" && <div className="alert ok">Your application is being reviewed. You can enroll once the registrar admits you.</div>}
      <div className="grid g2">
        <Upcoming items={cal} />
        <div className="card">
          <h2>My classes</h2>
          {live.length === 0 ? <Empty>No classes yet — <Link to="/enrollment">browse the schedule</Link>.</Empty> : (
            <table><tbody>{live.map((s) => (
              <tr key={s.id}><td><Link to={`/classes/${s.sectionId}`}>{s.sectionLabel}</Link><div className="small muted">{s.courseTitle}</div></td>
                <td className="small">{schedule(s)}<div className="muted">{s.room}</div></td>
                <td><Badge value={s.status} />{s.waitlistPosition && <div className="small muted">#{s.waitlistPosition} in line</div>}</td></tr>))}
            </tbody></table>)}
        </div>
      </div>
      <Recent />
    </div>
  );
}

function ProfessorDashboard() {
  const [sections] = useLoad(() => api.get<Section[]>("/teaching/sections"));
  const [cal] = useLoad(() => api.get<CalItem[]>(in14Days()));
  const current = sections?.filter((s) => s.status !== "CANCELLED") ?? [];
  return (
    <div className="stack">
      <div className="card">
        <h2>Sections</h2>
        <table>
          <thead><tr><th>Section</th><th>Term</th><th>Schedule</th><th>Enrolled</th><th className="num">Waitlist</th></tr></thead>
          <tbody>{current.map((s) => (
            <tr key={s.id}><td><Link to={`/classes/${s.id}`}>{s.label}</Link><div className="small muted">{s.courseTitle}</div></td>
              <td>{s.termCode}</td><td className="small">{schedule(s)} · {s.room}</td>
              <td><div className="row"><SeatBar used={s.enrolled} capacity={s.capacity} /><span className="small">{s.enrolled}/{s.capacity}</span></div></td>
              <td className="num">{s.waitlisted}</td></tr>))}
          </tbody>
        </table>
      </div>
      <div className="grid g2"><Upcoming items={cal} /><Recent /></div>
    </div>
  );
}

function AdminDashboard() {
  type Report = { rows: Record<string, string | number>[] };
  const [status] = useLoad(() => api.get<Report>("/reports/status-counts"));
  const [waits] = useLoad(() => api.get<Report>("/reports/waitlists"));
  const [risk] = useLoad(() => api.get<Report>("/reports/at-risk"));
  return (
    <div className="stack">
      <div className="grid g4">{status?.rows.map((r) => (
        <div key={String(r.status)} className="card stat"><div className="label">{String(r.status).replace("_", " ")}</div><div className="value">{r.students}</div></div>))}
      </div>
      <div className="grid g2">
        <div className="card"><h2>Waitlist demand</h2>
          {!waits?.rows.length ? <Empty>No waitlists.</Empty> : <table><tbody>{waits.rows.map((r, i) => (
            <tr key={i}><td>{r.section}<div className="small muted">{r.course_title}</div></td><td className="num">{r.enrolled}/{r.capacity}</td><td className="num"><Badge value={`${r.waitlisted} waiting`} tone="warn" /></td></tr>))}</tbody></table>}
        </div>
        <div className="card"><h2>Students at academic risk</h2>
          {!risk?.rows.length ? <Empty>No one at risk.</Empty> : <table><tbody>{risk.rows.map((r, i) => (
            <tr key={i}><td>{r.student}<div className="small muted">{r.student_number} · {r.program}</div></td><td><Badge value={String(r.status)} /></td>
              <td className="num">GPA {r.gpa ?? "—"}</td><td className="num small">{r.overdue_items} overdue</td></tr>))}</tbody></table>}
          <div className="small" style={{ marginTop: 8 }}><Link to="/admin/reports">All reports →</Link></div>
        </div>
      </div>
    </div>
  );
}

export default function Dashboard() {
  const { user } = useAuth();
  return (
    <>
      <div className="pagehead"><div><h1>Welcome, {user!.fullName.split(" ")[0] === "Dr." ? user!.fullName : user!.fullName.split(" ")[0]}</h1>
        <div className="muted">{new Date().toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "long" })}</div></div></div>
      {user!.role === "STUDENT" && <StudentDashboard />}
      {user!.role === "PROFESSOR" && <ProfessorDashboard />}
      {user!.role === "ADMIN" && <AdminDashboard />}
    </>
  );
}
