import { Link } from "react-router-dom";
import { api, fmtDateTime, money, relativeDue, schedule, type Account, type Advisee, type Enrollment, type Hold, type Notification, type Section, type Student } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { Badge, DataTable, Empty, Loading, PageHead, SeatBar } from "../components/ui";

interface CalItem { id: string; title: string; start: string; kind: string; detail?: string; link?: string; sectionId?: number }

const in14Days = () => {
  const from = new Date(); const to = new Date(Date.now() + 14 * 86_400_000);
  return `/calendar?from=${from.toISOString()}&to=${to.toISOString()}`;
};

function Upcoming({ items }: { items: CalItem[] | null }) {
  const due = items?.filter((i) => i.kind === "DEADLINE" || i.kind === "EXAM") ?? [];
  return (
    <section className="card" aria-labelledby="due-title">
      <div className="card-head"><h2 id="due-title">Due in the next 14 days</h2><Link to="/calendar" className="small">Calendar</Link></div>
      {!items ? <Loading /> : due.length === 0 ? <Empty>Nothing due. Enjoy the break.</Empty> : (
        <ul className="list">{due.map((i) => (
          <li key={i.id} className="list-row">
            <div className="grow">{i.link ? <Link to={i.link}>{i.title}</Link> : i.title}
              <div className="small muted">{fmtDateTime(i.start)} · {relativeDue(i.start)}</div></div>
            {i.detail && <Badge value={i.detail} tone={i.detail === "Submitted" ? "ok" : i.detail === "Not submitted" ? "warn" : "grey"} />}
          </li>))}
        </ul>)}
    </section>
  );
}

function Recent() {
  const [notes] = useLoad(() => api.get<Notification[]>("/notifications"));
  return (
    <section className="card" aria-labelledby="recent-title">
      <div className="card-head"><h2 id="recent-title">Recent activity</h2><Link to="/notifications" className="small">All notifications</Link></div>
      {!notes ? <Loading /> : !notes.length ? <Empty>No notifications yet.</Empty> : (
        <ul className="list">{notes.slice(0, 6).map((n) => (
          <li key={n.id}>
            <Link to={n.link ?? "/notifications"} style={{ fontWeight: n.readAt ? 400 : 650 }}>{!n.readAt && <span className="sr-only">Unread: </span>}{n.title}</Link>
            <div className="small muted">{n.body} · {fmtDateTime(n.createdAt)}</div></li>))}
        </ul>)}
    </section>
  );
}

const Stat = ({ label, children }: { label: string; children: React.ReactNode }) =>
  <div className="card stat"><div className="label">{label}</div><div className="value">{children}</div></div>;

function StudentDashboard() {
  const [me] = useLoad(() => api.get<Student>("/students/me"));
  const [seats] = useLoad(() => api.get<Enrollment[]>("/enrollments"));
  const [cal] = useLoad(() => api.get<CalItem[]>(in14Days()));
  const [holds] = useLoad(() => api.get<Hold[]>("/holds/me"));
  const [account] = useLoad(() => api.get<Account>("/account/me"));
  const [evals] = useLoad(() => api.get<unknown[]>("/evaluations/pending"));
  const blocking = holds?.filter((h) => h.blocksEnrollment) ?? [];
  const live = seats?.filter((s) => s.status === "ENROLLED" || s.status === "WAITLISTED") ?? [];
  const units = live.filter((s) => s.status === "ENROLLED").reduce((a, s) => a + s.units, 0);
  return (
    <div className="stack">
      <section aria-label="Academic summary" className="grid g4">
        <Stat label="Status">{me ? <Badge value={me.status} /> : "…"}</Stat>
        <Stat label="Cumulative GPA">{me?.gpa?.toFixed(2) ?? "—"}</Stat>
        <Stat label="Units earned">{me?.unitsEarned ?? 0}</Stat>
        <Stat label="Units this term">{units}</Stat>
      </section>
      {me?.status === "PROBATION" && <div className="alert warn"><b>You are on academic probation.</b> Your unit limit is reduced. Talk to your advisor, or ask the <Link to="/assistant">AI assistant</Link> to help you plan.</div>}
      {blocking.length > 0 && <div className="alert bad"><b>{blocking.length === 1 ? "A hold" : `${blocking.length} holds`} on your record stop{blocking.length === 1 ? "s" : ""} you from enrolling.</b> {blocking.map((h) => h.reason).join(" ")} <Link to="/records">See details</Link></div>}
      {account && account.pastDue > 0 && <div className="alert warn"><b>{money(account.pastDue)} is past due.</b> <Link to="/records">View your account</Link></div>}
      {evals && evals.length > 0 && <div className="alert info">{evals.length} course evaluation{evals.length > 1 ? "s are" : " is"} open. <Link to="/evaluations">Give anonymous feedback</Link></div>}
      {me?.status === "APPLICANT" && <div className="alert info">Your application is being reviewed. You can enroll once the registrar admits you.</div>}
      <div className="grid g2">
        <Upcoming items={cal} />
        <section className="card" aria-labelledby="classes-title">
          <div className="card-head"><h2 id="classes-title">My classes</h2><Link to="/enrollment" className="small">Enrollment</Link></div>
          {!seats ? <Loading /> : live.length === 0 ? <Empty>No classes yet. <Link to="/enrollment">Browse the schedule</Link>.</Empty> : (
            <DataTable label="My classes this term">
              <thead><tr><th>Class</th><th>Schedule</th><th>Status</th></tr></thead>
              <tbody>{live.map((s) => (
                <tr key={s.id}><td><Link to={`/classes/${s.sectionId}`}>{s.sectionLabel}</Link><div className="small muted">{s.courseTitle}</div></td>
                  <td className="small">{schedule(s)}<div className="muted">{s.room}</div></td>
                  <td><Badge value={s.status} />{s.waitlistPosition && <div className="small muted">#{s.waitlistPosition} in line</div>}</td></tr>))}
              </tbody>
            </DataTable>)}
        </section>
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
      <section className="card" aria-labelledby="sections-title">
        <div className="card-head"><h2 id="sections-title">My sections</h2><Link to="/classes" className="small">All teaching</Link></div>
        {!sections ? <Loading /> : (
          <DataTable label="Sections you teach">
            <thead><tr><th>Section</th><th>Term</th><th>Schedule</th><th>Enrolled</th><th className="num">Waitlist</th></tr></thead>
            <tbody>{current.map((s) => (
              <tr key={s.id}><td><Link to={`/classes/${s.id}`}>{s.label}</Link><div className="small muted">{s.courseTitle}</div></td>
                <td>{s.termCode}</td><td className="small">{schedule(s)} · {s.room}</td>
                <td><SeatBar used={s.enrolled} capacity={s.capacity} /></td>
                <td className="num">{s.waitlisted}</td></tr>))}
            </tbody>
          </DataTable>)}
      </section>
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
      <section aria-label="Students by status" className="grid g4">{status?.rows.map((r) => (
        <Stat key={String(r.status)} label={String(r.status).replace("_", " ")}>{r.students}</Stat>))}
      </section>
      <div className="grid g2">
        <section className="card" aria-labelledby="wait-title"><h2 id="wait-title">Waitlist demand</h2>
          {!waits ? <Loading /> : !waits.rows.length ? <Empty>No waitlists.</Empty> : (
            <DataTable label="Sections with a waitlist">
              <thead><tr><th>Section</th><th className="num">Enrolled</th><th className="num">Waiting</th></tr></thead>
              <tbody>{waits.rows.map((r, i) => (
                <tr key={i}><td>{r.section}<div className="small muted">{r.course_title}</div></td><td className="num">{r.enrolled}/{r.capacity}</td>
                  <td className="num"><Badge value={`${r.waitlisted} waiting`} tone="warn" /></td></tr>))}</tbody>
            </DataTable>)}
        </section>
        <section className="card" aria-labelledby="risk-title">
          <div className="card-head"><h2 id="risk-title">Students at academic risk</h2><Link to="/admin/reports" className="small">All reports</Link></div>
          {!risk ? <Loading /> : !risk.rows.length ? <Empty>No one at risk.</Empty> : (
            <DataTable label="At-risk students: status, GPA and overdue work">
              <thead><tr><th>Student</th><th>Status</th><th className="num">GPA</th><th className="num">Overdue</th></tr></thead>
              <tbody>{risk.rows.map((r, i) => (
                <tr key={i}><td>{r.student}<div className="small muted">{r.student_number} · {r.program}</div></td><td><Badge value={String(r.status)} /></td>
                  <td className="num">{r.gpa ?? "—"}</td><td className="num">{r.overdue_items}</td></tr>))}</tbody>
            </DataTable>)}
        </section>
      </div>
    </div>
  );
}

/** ADV-01: the advisor's day: plans to review and students who may need attention. */
function AdvisorDashboard() {
  const [list] = useLoad(() => api.get<Advisee[]>("/advising/advisees"));
  const [cal] = useLoad(() => api.get<CalItem[]>(in14Days()));
  const review = list?.filter((a) => a.planStatus === "SUBMITTED") ?? [];
  const attention = list?.filter((a) => a.status === "PROBATION" || a.activeHolds > 0) ?? [];
  return (
    <div className="stack">
      <section aria-label="Caseload summary" className="grid g3">
        <Stat label="Advisees">{list?.length ?? "…"}</Stat>
        <Stat label="Plans to review">{review.length}</Stat>
        <Stat label="Need attention">{attention.length}</Stat>
      </section>
      <div className="grid g2">
        <section className="card" aria-labelledby="rev-h">
          <div className="card-head"><h2 id="rev-h">Plans waiting for you</h2><Link to="/advising" className="small">All advisees</Link></div>
          {!list ? <Loading /> : !review.length ? <Empty>Nothing to review.</Empty> : (
            <ul className="list">{review.map((a) => <li key={a.studentId} className="list-row"><Link to={`/advising/${a.studentId}`}>{a.fullName}</Link><span className="small muted">{a.programCode}</span></li>)}</ul>)}
          <h2 style={{ marginTop: 16 }}>Probation or holds</h2>
          {!list ? null : !attention.length ? <Empty>No one right now.</Empty> : (
            <ul className="list">{attention.map((a) => (
              <li key={a.studentId} className="list-row"><Link to={`/advising/${a.studentId}`}>{a.fullName}</Link>
                {a.status === "PROBATION" && <Badge value="PROBATION" />}{a.activeHolds > 0 && <Badge value={`${a.activeHolds} hold${a.activeHolds > 1 ? "s" : ""}`} tone="bad" />}</li>))}
            </ul>)}
        </section>
        <Upcoming items={cal} />
      </div>
      <Recent />
    </div>
  );
}

export default function Dashboard() {
  const { user } = useAuth();
  const first = user!.fullName.startsWith("Dr.") ? user!.fullName : user!.fullName.split(" ")[0];
  return (
    <>
      <PageHead title={`Welcome, ${first}`} subtitle={new Date().toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "long", year: "numeric" })} />
      {user!.role === "STUDENT" && <StudentDashboard />}
      {user!.role === "PROFESSOR" && <ProfessorDashboard />}
      {user!.role === "ADMIN" && <AdminDashboard />}
      {user!.role === "ADVISOR" && <AdvisorDashboard />}
    </>
  );
}
