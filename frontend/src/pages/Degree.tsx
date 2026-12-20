import { useState, type FormEvent } from "react";
import { api, type Course, type DegreeAudit, type Plan } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { Badge, Empty, ErrorBox, Loading, Notice, PageHead } from "../components/ui";

const OUTCOME_TONE: Record<string, string> = { COMPLETE: "ok", IN_PROGRESS: "", PLANNED: "warn", INCOMPLETE: "bad" };
const OUTCOME_LABEL: Record<string, string> = { COMPLETE: "Complete", IN_PROGRESS: "In progress", PLANNED: "Planned", INCOMPLETE: "Not yet met" };
const PROGRESS_LABEL: Record<string, string> = { DONE: "done", IN_PROGRESS: "in progress", PLANNED: "planned", MISSING: "still needed" };
const PLAN_TONE: Record<string, string> = { DRAFT: "grey", SUBMITTED: "warn", APPROVED: "ok", RETURNED: "bad" };

/** Student page: degree audit (AUD-01…03) and the multi-term plan (PLN-01…05). */
export default function Degree() {
  const { user } = useAuth();
  return (
    <>
      <PageHead title="Degree progress" subtitle="What you have done, what you are taking and what is still needed to graduate." />
      <DegreeView studentId={user!.studentId!} self />
    </>
  );
}

/** Shared with the advisor workspace: `self` shows the student's own actions, otherwise the advisor's review. */
export function DegreeView({ studentId, self = false }: { studentId: number; self?: boolean }) {
  const base = self ? "/degree/me" : `/degree/students/${studentId}`;
  const [audit, auditError, reloadAudit] = useLoad(() => api.get<DegreeAudit>(`${base}/audit`), [base]);
  const [plan, planError, , setPlan] = useLoad(() => api.get<Plan>(`${base}/plan`), [base]);
  const onPlan = (p: Plan) => { setPlan(p); reloadAudit(); };
  return (
    <div className="stack">
      <ErrorBox error={auditError ?? planError} />
      {!audit ? <Loading /> : <AuditView audit={audit} />}
      {plan && <PlanView plan={plan} studentId={studentId} self={self} onChange={onPlan} />}
    </div>
  );
}

function AuditView({ audit }: { audit: DegreeAudit }) {
  return (
    <>
      <section className="card" aria-labelledby="audit-title">
        <div className="card-head">
          <h2 id="audit-title">{audit.programName} <span className="muted">({audit.programCode})</span></h2>
          {audit.eligibleToGraduate ? <Badge value="Eligible to graduate" tone="ok" /> : <Badge value="Not yet eligible" tone="grey" />}
        </div>
        <div className="progress" role="progressbar" aria-label="Units earned toward the degree"
          aria-valuemin={0} aria-valuemax={100} aria-valuenow={audit.percentComplete} aria-valuetext={`${audit.percentComplete}% complete`}>
          <span style={{ width: `${audit.percentComplete}%` }} />
        </div>
        <div className="grid g4" style={{ marginTop: 12 }}>
          <div className="stat"><div className="label">Units earned</div><div className="value">{audit.unitsEarned} / {audit.requiredUnits}</div></div>
          <div className="stat"><div className="label">In progress</div><div className="value">{audit.unitsInProgress}</div></div>
          <div className="stat"><div className="label">Planned</div><div className="value">{audit.unitsPlanned}</div></div>
          <div className="stat"><div className="label">GPA (min {audit.minGpa.toFixed(2)})</div>
            <div className="value">{audit.gpa?.toFixed(2) ?? "—"} {!audit.gpaMet && audit.gpa != null && <Badge value="Below minimum" tone="bad" />}</div></div>
        </div>
      </section>
      <section className="card" aria-labelledby="req-title">
        <h2 id="req-title">Requirements</h2>
        {audit.requirements.length === 0 && <Empty>No requirement groups are set up for this program yet.</Empty>}
        {audit.requirements.map((r) => (
          <div className="req" key={r.id}>
            <div className="req-head">
              <h3 style={{ margin: 0 }}>{r.name}</h3>
              <Badge value={OUTCOME_LABEL[r.outcome]} tone={OUTCOME_TONE[r.outcome]} />
            </div>
            <div className="small muted">
              {r.minCourses != null ? `${r.coursesDone} of ${r.minCourses} courses` : `${r.unitsDone} of ${r.minUnits} units`}
              {r.minGrade && <> · grade {r.minGrade} or better</>}{r.description && <> · {r.description}</>}
            </div>
            <ul className="course-pills">
              {r.courses.map((c) => (
                <li key={c.courseId} className={`pill ${c.progress}`}>
                  <b>{c.code}</b> {c.grade && <>({c.grade})</>} <span className="small muted">{PROGRESS_LABEL[c.progress]}{c.termCode && c.progress !== "DONE" ? ` · ${c.termCode}` : ""}</span>
                  {c.note && <div className="small warn-text">{c.note}</div>}
                </li>))}
            </ul>
          </div>))}
      </section>
    </>
  );
}

function PlanView({ plan, studentId, self, onChange }: { plan: Plan; studentId: number; self: boolean; onChange: (p: Plan) => void }) {
  const [terms] = useLoad(() => api.get<{ id: number; code: string; name: string }[]>("/degree/plan-terms"));
  const [courses] = useLoad(() => api.get<Course[]>("/catalog/courses"));
  const [f, setF] = useState({ termId: "", courseId: "" });
  const [comment, setComment] = useState("");
  const [error, setError] = useState<unknown>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const run = async (p: Promise<Plan>, msg: string) => {
    setError(null); setNotice(null);
    try { onChange(await p); setNotice(msg); } catch (e) { setError(e); }
  };
  const add = (e: FormEvent) => {
    e.preventDefault();
    const code = courses?.find((c) => c.id === Number(f.courseId))?.code;
    run(api.post<Plan>(`/degree/students/${studentId}/plan/items`, { termId: Number(f.termId), courseId: Number(f.courseId) }), `${code} added to your plan.`);
  };
  const editable = self && plan.status !== "SUBMITTED";
  return (
    <section className="card" aria-labelledby="plan-title">
      <div className="card-head">
        <h2 id="plan-title">Academic plan</h2>
        <Badge value={plan.status} tone={PLAN_TONE[plan.status]} />
      </div>
      {plan.comment && <p className="small" style={{ marginTop: 0 }}><b>{plan.reviewedBy ?? "Advisor"}:</b> {plan.comment}</p>}
      <ErrorBox error={error} />
      <Notice>{notice}</Notice>
      {plan.warnings.length > 0 && (
        <div className="alert info"><b>Check before submitting</b>
          <ul>{plan.warnings.map((w, i) => <li key={i}><code>{w.rule}</code> {w.message}</li>)}</ul></div>)}
      {plan.terms.length === 0 ? <Empty>No courses planned yet.</Empty> : (
        <div className="plan-terms">{plan.terms.map((t) => (
          <div className="plan-term" key={t.termId}>
            <h3>{t.termName} <span className="small muted">· {t.units} units</span></h3>
            <ul>{t.items.map((i) => (
              <li key={i.id}>
                <div><b>{i.courseCode}</b> <span className="small">{i.courseTitle}</span>
                  {i.warnings.map((w) => <div key={w} className="small warn-text">{w}</div>)}</div>
                {editable && <button className="small" onClick={() => run(api.del<Plan>(`/degree/students/${studentId}/plan/items/${i.id}`), `${i.courseCode} removed.`)}>
                  Remove<span className="sr-only"> {i.courseCode} from {t.termName}</span></button>}
              </li>))}
            </ul>
          </div>))}
        </div>)}

      {editable && (
        <form className="toolbar" onSubmit={add} style={{ marginTop: 14 }} aria-label="Add a course to the plan">
          <label>Term
            <select value={f.termId} onChange={(e) => setF({ ...f, termId: e.target.value })} required>
              <option value="">Choose…</option>{terms?.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
            </select></label>
          <label>Course
            <select value={f.courseId} onChange={(e) => setF({ ...f, courseId: e.target.value })} required>
              <option value="">Choose…</option>{courses?.filter((c) => c.active).map((c) => <option key={c.id} value={c.id}>{c.code} · {c.title}</option>)}
            </select></label>
          <button className="primary">Add to plan</button>
          {plan.terms.length > 0 && plan.status !== "APPROVED" &&
            <button type="button" onClick={() => run(api.post<Plan>("/degree/me/plan/submit"), "Plan sent to your advisor for review.")}>Submit for review</button>}
        </form>)}
      {self && plan.status === "SUBMITTED" && <p className="small muted">Your advisor is reviewing this plan. You can change it again once it has been reviewed.</p>}

      {!self && plan.status === "SUBMITTED" && (
        <form className="stack" style={{ marginTop: 14 }} onSubmit={(e) => e.preventDefault()} aria-label="Review the plan">
          <label>Comment for the student<textarea rows={2} value={comment} onChange={(e) => setComment(e.target.value)} /></label>
          <div className="row">
            <button type="button" className="primary" onClick={() => run(api.post<Plan>(`/degree/students/${studentId}/plan/review`, { approve: true, comment: comment || null }), "Plan approved.")}>Approve plan</button>
            <button type="button" onClick={() => run(api.post<Plan>(`/degree/students/${studentId}/plan/review`, { approve: false, comment: comment || null }), "Plan returned to the student.")}>Return with comments</button>
          </div>
        </form>)}
    </section>
  );
}
