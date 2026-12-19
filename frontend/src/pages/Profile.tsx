import { useEffect, useState, type FormEvent } from "react";
import { api, fmtDate, fmtDateTime, type Student } from "../api";
import { useLoad } from "../hooks";
import { Badge, ErrorBox } from "../components/ui";

interface History { fromStatus?: string; toStatus: string; reason?: string; changedBy: string; changedAt: string }

export default function Profile() {
  const [me, , reload] = useLoad(() => api.get<Student>("/students/me"));
  const [history] = useLoad(() => api.get<History[]>("/students/me/status-history"));
  const [f, setF] = useState({ phone: "", address: "" });
  const [error, setError] = useState<unknown>(null);
  const [saved, setSaved] = useState(false);
  useEffect(() => { if (me) setF({ phone: me.phone ?? "", address: me.address ?? "" }); }, [me]);
  if (!me) return null;
  const save = async (e: FormEvent) => {
    e.preventDefault();
    try { await api.put("/students/me", f); setSaved(true); reload(); } catch (err) { setError(err); }
  };
  return (
    <>
      <div className="pagehead"><div><h1>{me.fullName}</h1><div className="muted">{me.studentNumber} · {me.email}</div></div><Badge value={me.status} /></div>
      <div className="grid g2">
        <div className="card">
          <h2>Academic record</h2>
          <table><tbody>
            <tr><td className="muted">Program</td><td>{me.programName ?? "—"}</td></tr>
            <tr><td className="muted">Admitted</td><td>{me.admittedOn ? fmtDate(me.admittedOn) : "—"}</td></tr>
            <tr><td className="muted">Date of birth</td><td>{me.dateOfBirth ? fmtDate(me.dateOfBirth) : "—"}</td></tr>
            <tr><td className="muted">GPA / units earned</td><td>{me.gpa?.toFixed(2) ?? "—"} / {me.unitsEarned}</td></tr>
          </tbody></table>
          <p className="small muted">Program and status changes are handled by the registrar.</p>
        </div>
        <form className="card" onSubmit={save}>
          <h2>Contact details</h2><ErrorBox error={error} />{saved && <div className="alert ok">Saved.</div>}
          <label>Phone<input value={f.phone} onChange={(e) => setF({ ...f, phone: e.target.value })} /></label>
          <label>Address<input value={f.address} onChange={(e) => setF({ ...f, address: e.target.value })} /></label>
          <button className="primary">Save</button>
        </form>
      </div>
      <div className="card" style={{ marginTop: 16 }}>
        <h2>Status history</h2>
        <table><tbody>{history?.map((h, i) => (
          <tr key={i}><td className="small">{fmtDateTime(h.changedAt)}</td><td>{h.fromStatus && <><Badge value={h.fromStatus} /> → </>}<Badge value={h.toStatus} /></td>
            <td>{h.reason}</td><td className="small muted">{h.changedBy}</td></tr>))}</tbody></table>
      </div>
    </>
  );
}
