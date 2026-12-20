import { useState, type FormEvent } from "react";
import { api, fmtDateTime, type Term } from "../../api";
import { useLoad } from "../../hooks";
import { DataTable, Empty, ErrorBox, Loading, Notice, PageHead } from "../../components/ui";

interface Appointment { id: number; termId: number; termCode: string; minUnitsEarned: number; opensAt: string }
interface Rollover { sectionsCopied: number; sectionsSkipped: number; appointmentsCopied: number; categoriesCopied: number; sections: string[]; dryRun: boolean }

/** APT-01/02 enrollment appointments and ROL-01/02 term rollover. */
export default function Terms() {
  const [terms] = useLoad(() => api.get<Term[]>("/catalog/terms"));
  return (
    <>
      <PageHead title="Terms & rollover" subtitle="Registration times by units earned, and copying a term’s timetable into the next one." />
      <div className="stack">
        <Appointments terms={terms} />
        <RolloverForm terms={terms} />
      </div>
    </>
  );
}

function Appointments({ terms }: { terms: Term[] | null }) {
  const [list, error, reload] = useLoad(() => api.get<Appointment[]>("/admin/appointments"));
  const [f, setF] = useState({ termId: "", minUnitsEarned: "0", opensAt: "" });
  const [err, setErr] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const add = async (e: FormEvent) => {
    e.preventDefault(); setErr(null); setDone(null);
    try {
      await api.post("/admin/appointments", { termId: Number(f.termId), minUnitsEarned: Number(f.minUnitsEarned), opensAt: new Date(f.opensAt).toISOString() });
      setDone("Appointment saved."); reload();
    } catch (x) { setErr(x); }
  };
  return (
    <section className="card" aria-labelledby="apt-h">
      <h2 id="apt-h">Enrollment appointments</h2>
      <p className="small muted" style={{ marginTop: 0 }}>Students may register from the time of the highest band they reach. More units must never mean a later time.</p>
      <ErrorBox error={err ?? error} /><Notice>{done}</Notice>
      {!list ? <Loading /> : !list.length ? <Empty>No appointments: registration opens for everyone with the term.</Empty> : (
        <DataTable label="Appointment bands">
          <thead><tr><th>Term</th><th className="num">Units earned from</th><th>Opens</th><th><span className="sr-only">Actions</span></th></tr></thead>
          <tbody>{list.map((a) => (
            <tr key={a.id}><td>{a.termCode}</td><td className="num">{a.minUnitsEarned}</td><td>{fmtDateTime(a.opensAt)}</td>
              <td><button className="small" onClick={async () => { await api.del(`/admin/appointments/${a.id}`); reload(); }}>
                Delete<span className="sr-only"> {a.termCode} {a.minUnitsEarned}+ units</span></button></td></tr>))}
          </tbody>
        </DataTable>)}
      <form className="toolbar" style={{ marginTop: 14 }} onSubmit={add} aria-label="Add an appointment">
        <label className="narrow">Term<select value={f.termId} onChange={(e) => setF({ ...f, termId: e.target.value })} required>
          <option value="">Choose…</option>{terms?.map((t) => <option key={t.id} value={t.id}>{t.code}</option>)}</select></label>
        <label className="narrow">Units earned from<input type="number" min="0" value={f.minUnitsEarned} onChange={(e) => setF({ ...f, minUnitsEarned: e.target.value })} required /></label>
        <label>Opens at<input type="datetime-local" value={f.opensAt} onChange={(e) => setF({ ...f, opensAt: e.target.value })} required /></label>
        <button className="primary">Save appointment</button>
      </form>
    </section>
  );
}

function RolloverForm({ terms }: { terms: Term[] | null }) {
  const [f, setF] = useState({ fromTermId: "", toTermId: "", copyInstructors: true, copyAppointments: true, copyGradeCategories: true });
  const [result, setResult] = useState<Rollover | null>(null);
  const [err, setErr] = useState<unknown>(null);
  const run = async (dryRun: boolean) => {
    setErr(null);
    try { setResult(await api.post<Rollover>("/admin/rollover", { ...f, fromTermId: Number(f.fromTermId), toTermId: Number(f.toTermId), dryRun })); }
    catch (x) { setErr(x); }
  };
  const box = (k: "copyInstructors" | "copyAppointments" | "copyGradeCategories", label: string) => (
    <label className="row" style={{ margin: 0, fontWeight: 500 }}><input type="checkbox" style={{ width: "auto", minHeight: 0 }} checked={f[k]} onChange={(e) => setF({ ...f, [k]: e.target.checked })} />{label}</label>);
  return (
    <section className="card" aria-labelledby="roll-h">
      <h2 id="roll-h">Term rollover</h2>
      <p className="small muted" style={{ marginTop: 0 }}>Copies every class section into the new term. Sections that already exist there are skipped, so it is safe to run twice. Try a preview first.</p>
      <ErrorBox error={err} />
      <form className="stack" onSubmit={(e) => { e.preventDefault(); run(true); }}>
        <div className="grid g2">
          <label>From term<select value={f.fromTermId} onChange={(e) => setF({ ...f, fromTermId: e.target.value })} required>
            <option value="">Choose…</option>{terms?.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}</select></label>
          <label>To term<select value={f.toTermId} onChange={(e) => setF({ ...f, toTermId: e.target.value })} required>
            <option value="">Choose…</option>{terms?.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}</select></label>
        </div>
        <div className="row">{box("copyInstructors", "Keep instructors")}{box("copyAppointments", "Copy appointment bands")}{box("copyGradeCategories", "Copy gradebook categories")}</div>
        <div className="row"><button>Preview</button>
          <button type="button" className="primary" disabled={!result?.dryRun} onClick={() => confirm("Copy the sections now?") && run(false)}>Run rollover</button></div>
      </form>
      <div role="status" aria-live="polite">
        {result && (
          <div className={`alert ${result.dryRun ? "info" : "ok"}`} style={{ marginTop: 12 }}>
            <b>{result.dryRun ? "Preview" : "Done"}:</b> {result.sectionsCopied} sections {result.dryRun ? "would be" : ""} copied, {result.sectionsSkipped} skipped,
            {" "}{result.appointmentsCopied} appointment bands, {result.categoriesCopied} gradebook categories.
            {result.sections.length > 0 && <div className="small">{result.sections.join(", ")}</div>}
          </div>)}
      </div>
    </section>
  );
}
