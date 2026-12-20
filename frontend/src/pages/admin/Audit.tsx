import { useState } from "react";
import { api, fmtDateTime } from "../../api";
import { useLoad } from "../../hooks";
import { DataTable, Empty, ErrorBox, Loading, PageHead } from "../../components/ui";

interface Entry { id: number; tableName: string; rowId: string; action: string; changes: string; studentId?: number; studentName?: string; changedBy: string; changedAt: string }

/** Renders {"col": [old, new]} for updates, or the row for inserts and deletes. */
function Changes({ json, action }: { json: string; action: string }) {
  let data: Record<string, unknown> = {};
  try { data = JSON.parse(json); } catch { return <span className="mono">{json}</span>; }
  const keys = Object.keys(data);
  if (!keys.length) return <span className="muted">—</span>;
  return (
    <ul style={{ margin: 0, paddingLeft: 18 }}>{keys.slice(0, 8).map((k) => {
      const v = data[k];
      return <li key={k} className="small"><b>{k}</b>: {action === "UPDATE" && Array.isArray(v)
        ? <>{String(v[0] ?? "∅")} → {String(v[1] ?? "∅")}</> : String(v ?? "∅")}</li>;
    })}{keys.length > 8 && <li className="small muted">…{keys.length - 8} more</li>}</ul>);
}

/** AUD-LOG-01/02: every change to sensitive tables, with who made it. */
export default function Audit() {
  const [tables] = useLoad(() => api.get<string[]>("/admin/audit/tables"));
  const [table, setTable] = useState("");
  const [studentId, setStudentId] = useState("");
  const q = new URLSearchParams({ limit: "200", ...(table ? { table } : {}), ...(studentId ? { studentId } : {}) }).toString();
  const [list, error] = useLoad(() => api.get<Entry[]>(`/admin/audit?${q}`), [q]);
  return (
    <>
      <PageHead title="Audit log" subtitle="Recorded by the database itself, so changes made outside the app are logged too. Passwords are never stored here." />
      <section className="card" style={{ marginBottom: 16 }} aria-label="Filters">
        <div className="toolbar" style={{ marginBottom: 0 }}>
          <label className="narrow">Table<select value={table} onChange={(e) => setTable(e.target.value)}>
            <option value="">All tables</option>{tables?.map((t) => <option key={t}>{t}</option>)}</select></label>
          <label className="narrow">Student id<input inputMode="numeric" value={studentId} onChange={(e) => setStudentId(e.target.value.replace(/\D/g, ""))} /></label>
        </div>
      </section>
      <ErrorBox error={error} />
      <section className="card" aria-label="Changes">
        {!list ? <Loading /> : !list.length ? <Empty>No changes match.</Empty> : (
          <DataTable label="Audit entries">
            <thead><tr><th>When</th><th>Who</th><th>What</th><th>Student</th><th>Changes</th></tr></thead>
            <tbody>{list.map((e) => (
              <tr key={e.id}><td className="small">{fmtDateTime(e.changedAt)}</td><td>{e.changedBy}</td>
                <td><code>{e.action.toLowerCase()}</code> {e.tableName} <span className="small muted">#{e.rowId}</span></td>
                <td>{e.studentName ?? ""}</td><td><Changes json={e.changes} action={e.action} /></td></tr>))}
            </tbody>
          </DataTable>)}
      </section>
    </>
  );
}
