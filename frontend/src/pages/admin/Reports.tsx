import { useEffect, useState } from "react";
import { api, type Term } from "../../api";
import { useLoad } from "../../hooks";
import { Empty, ErrorBox } from "../../components/ui";

interface Info { id: string; title: string; description: string; needsTerm: boolean }
interface Report { info: Info; columns: string[]; rows: Record<string, unknown>[] }

export default function Reports() {
  const [catalogue] = useLoad(() => api.get<Info[]>("/reports"));
  const [terms] = useLoad(() => api.get<Term[]>("/catalog/terms"));
  const [id, setId] = useState("section-enrollment");
  const [termId, setTermId] = useState<number | null>(null);
  useEffect(() => { if (terms && !termId) setTermId((terms.find((t) => t.current) ?? terms[0])?.id ?? null); }, [terms, termId]);
  const info = catalogue?.find((r) => r.id === id);
  const q = info?.needsTerm && termId ? `?termId=${termId}` : "";
  const ready = info && (!info.needsTerm || termId);
  const [report, error] = useLoad(() => (ready ? api.get<Report>(`/reports/${id}${q}`) : Promise.resolve(null)), [id, q, ready]);

  return (
    <>
      <div className="pagehead"><div><h1>Reports</h1><div className="muted">{info?.description}</div></div>
        <div className="row">
          <select style={{ width: 240 }} value={id} onChange={(e) => setId(e.target.value)}>{catalogue?.map((r) => <option key={r.id} value={r.id}>{r.title}</option>)}</select>
          {info?.needsTerm && <select style={{ width: 160 }} value={termId ?? ""} onChange={(e) => setTermId(Number(e.target.value))}>{terms?.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}</select>}
          <button onClick={() => api.download(`/reports/${id}/csv${q}`, `${id}.csv`)}>Export CSV</button>
        </div></div>
      <ErrorBox error={error} />
      <div className="card">
        {!report?.rows.length ? <Empty>No rows.</Empty> : (
          <table>
            <thead><tr>{report.columns.map((c) => <th key={c}>{c.replace(/_/g, " ")}</th>)}</tr></thead>
            <tbody>{report.rows.map((r, i) => (
              <tr key={i}>{report.columns.map((c) => <td key={c} className={typeof r[c] === "number" ? "num" : ""}>{r[c] == null ? "—" : String(r[c])}</td>)}</tr>))}
            </tbody>
          </table>)}
      </div>
    </>
  );
}
