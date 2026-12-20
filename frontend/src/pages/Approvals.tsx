import { useState } from "react";
import { api, fmtDateTime, type OverrideReq } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { Badge, DataTable, Empty, ErrorBox, Loading, Notice, PageHead } from "../components/ui";

interface GradeChange { id: number; enrollmentId: number; studentName: string; section: string; oldGrade?: string; newGrade: string; reason: string; status: string; requestedBy: string; createdAt: string; decidedBy?: string; decisionNote?: string }
const TONE: Record<string, string> = { PENDING: "warn", APPROVED: "ok", DENIED: "bad", USED: "grey", CANCELLED: "grey" };

/** OVR-03 (instructors decide permission requests) and GCR-02 (the registrar decides grade changes). */
export default function Approvals() {
  const { user } = useAuth();
  const admin = user!.role === "ADMIN";
  const [overrides, oErr, reloadO] = useLoad(() => api.get<OverrideReq[]>("/overrides"));
  const [changes, gErr, reloadG] = useLoad(() => api.get<GradeChange[]>("/grade-changes"));
  const [error, setError] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const decide = async (path: string, approve: boolean, what: string, after: () => void) => {
    const note = approve ? "" : prompt(`Reason for denying (${what})`) ?? null;
    if (note === null) return;
    setError(null); setDone(null);
    try { await api.post(path, { approve, note: note || null }); setDone(`${approve ? "Approved" : "Denied"}: ${what}.`); after(); } catch (x) { setError(x); }
  };
  return (
    <>
      <PageHead title="Approvals" subtitle={admin ? "Permission requests and grade changes across the institution." : "Permission requests for your classes and the grade changes you have asked for."} />
      <ErrorBox error={error ?? oErr ?? gErr} /><Notice>{done}</Notice>
      <section className="card" aria-labelledby="ovr-h" style={{ marginBottom: 16 }}>
        <h2 id="ovr-h">Permission requests</h2>
        {!overrides ? <Loading /> : !overrides.length ? <Empty>No requests.</Empty> : (
          <DataTable label="Permission request list">
            <thead><tr><th>Student</th><th>Class</th><th>Type</th><th>Reason</th><th>Status</th><th><span className="sr-only">Actions</span></th></tr></thead>
            <tbody>{overrides.map((o) => (
              <tr key={o.id}><td>{o.studentName}<div className="small muted">{fmtDateTime(o.requestedAt)}</div></td><td>{o.section}</td>
                <td>{o.overrideType === "CAPACITY" ? "Seat in full class" : "Prerequisite waiver"}</td><td className="small">{o.reason}</td>
                <td><Badge value={o.status} tone={TONE[o.status]} />{o.decidedBy && <div className="small muted">{o.decidedBy}</div>}</td>
                <td>{o.status === "PENDING" && <div className="cell-actions">
                  <button className="small primary" onClick={() => decide(`/overrides/${o.id}/decision`, true, `${o.studentName}, ${o.section}`, reloadO)}>Approve<span className="sr-only"> {o.studentName} for {o.section}</span></button>
                  <button className="small" onClick={() => decide(`/overrides/${o.id}/decision`, false, `${o.studentName}, ${o.section}`, reloadO)}>Deny<span className="sr-only"> {o.studentName} for {o.section}</span></button>
                </div>}</td></tr>))}
            </tbody>
          </DataTable>)}
      </section>
      <section className="card" aria-labelledby="gcr-h">
        <h2 id="gcr-h">Grade changes</h2>
        {!admin && <p className="small muted" style={{ marginTop: 0 }}>After a term ends, ask for a grade change from the class’s Gradebook tab. The registrar decides.</p>}
        {!changes ? <Loading /> : !changes.length ? <Empty>No grade change requests.</Empty> : (
          <DataTable label="Grade change list">
            <thead><tr><th>Student</th><th>Class</th><th>Change</th><th>Reason</th><th>Status</th>{admin && <th><span className="sr-only">Actions</span></th>}</tr></thead>
            <tbody>{changes.map((g) => (
              <tr key={g.id}><td>{g.studentName}<div className="small muted">by {g.requestedBy}</div></td><td>{g.section}</td>
                <td><b>{g.oldGrade ?? "—"}</b> → <b>{g.newGrade}</b></td><td className="small">{g.reason}</td>
                <td><Badge value={g.status} tone={TONE[g.status]} />{g.decisionNote && <div className="small muted">{g.decisionNote}</div>}</td>
                {admin && <td>{g.status === "PENDING" && <div className="cell-actions">
                  <button className="small primary" onClick={() => decide(`/grade-changes/${g.id}/decision`, true, `${g.studentName} ${g.oldGrade}→${g.newGrade}`, reloadG)}>Approve<span className="sr-only"> grade change for {g.studentName}</span></button>
                  <button className="small" onClick={() => decide(`/grade-changes/${g.id}/decision`, false, `${g.studentName} ${g.oldGrade}→${g.newGrade}`, reloadG)}>Deny<span className="sr-only"> grade change for {g.studentName}</span></button>
                </div>}</td>}</tr>))}
            </tbody>
          </DataTable>)}
      </section>
    </>
  );
}
