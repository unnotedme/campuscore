import { useEffect, useState, type FormEvent } from "react";
import { api, fmtDate, fmtDateTime, type Student } from "../api";
import { useLoad } from "../hooks";
import { Badge, DataTable, ErrorBox, Loading, Notice, PageHead } from "../components/ui";

interface History { fromStatus?: string; toStatus: string; reason?: string; changedBy: string; changedAt: string }

export default function Profile() {
  const [me, , reload] = useLoad(() => api.get<Student>("/students/me"));
  const [history] = useLoad(() => api.get<History[]>("/students/me/status-history"));
  const [f, setF] = useState({ phone: "", address: "" });
  const [error, setError] = useState<unknown>(null);
  const [saved, setSaved] = useState<string | null>(null);
  useEffect(() => { if (me) setF({ phone: me.phone ?? "", address: me.address ?? "" }); }, [me]);
  if (!me) return <><PageHead title="My profile" /><Loading /></>;
  const save = async (e: FormEvent) => {
    e.preventDefault(); setError(null); setSaved(null);
    try { await api.put("/students/me", f); setSaved("Contact details saved."); reload(); } catch (err) { setError(err); }
  };
  return (
    <>
      <PageHead title={me.fullName} subtitle={<>{me.studentNumber} · {me.email}</>} actions={<Badge value={me.status} />} />
      <div className="grid g2">
        <section className="card" aria-labelledby="rec-title">
          <h2 id="rec-title">Academic record</h2>
          <table><tbody>
            <tr><th scope="row">Program</th><td>{me.programName ?? "—"}</td></tr>
            <tr><th scope="row">Admitted</th><td>{me.admittedOn ? fmtDate(me.admittedOn) : "—"}</td></tr>
            <tr><th scope="row">Date of birth</th><td>{me.dateOfBirth ? fmtDate(me.dateOfBirth) : "—"}</td></tr>
            <tr><th scope="row">GPA / units earned</th><td>{me.gpa?.toFixed(2) ?? "—"} / {me.unitsEarned}</td></tr>
          </tbody></table>
          <p className="small muted">Program and status changes are handled by the registrar.</p>
        </section>
        <form className="card" onSubmit={save} aria-labelledby="contact-title">
          <h2 id="contact-title">Contact details</h2><ErrorBox error={error} /><Notice>{saved}</Notice>
          <label>Phone<input type="tel" autoComplete="tel" value={f.phone} onChange={(e) => setF({ ...f, phone: e.target.value })} /></label>
          <label>Address<input autoComplete="street-address" value={f.address} onChange={(e) => setF({ ...f, address: e.target.value })} /></label>
          <button className="primary">Save changes</button>
        </form>
      </div>
      <section className="card" style={{ marginTop: 16 }} aria-labelledby="hist-title">
        <h2 id="hist-title">Status history</h2>
        <DataTable label="Status changes">
          <thead><tr><th>Date</th><th>Change</th><th>Reason</th><th>By</th></tr></thead>
          <tbody>{history?.map((h, i) => (
            <tr key={i}><td className="small">{fmtDateTime(h.changedAt)}</td><td>{h.fromStatus && <><Badge value={h.fromStatus} /> <span aria-hidden="true">→</span><span className="sr-only">to</span> </>}<Badge value={h.toStatus} /></td>
              <td>{h.reason}</td><td className="small muted">{h.changedBy}</td></tr>))}</tbody>
        </DataTable>
      </section>
    </>
  );
}
