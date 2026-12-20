import { useEffect, useState } from "react";
import { api, type Term } from "../../api";
import { useLoad } from "../../hooks";
import { DataTable, Empty, ErrorBox, Loading, PageHead } from "../../components/ui";

interface Info { id: string; title: string; description: string; needsTerm: boolean }
interface Report { info: Info; columns: string[]; rows: Record<string, unknown>[] }

const heading = (c: string) => c.replace(/_/g, " ");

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
      <PageHead title="Reports" subtitle="Administrative reports from live enrollment and grade data" />
      <section className="card" style={{ marginBottom: 16 }} aria-label="Report options">
        <div className="toolbar" style={{ marginBottom: 0 }}>
          <label>Report<select value={id} onChange={(e) => setId(e.target.value)}>{catalogue?.map((r) => <option key={r.id} value={r.id}>{r.title}</option>)}</select></label>
          {info?.needsTerm && <label className="narrow">Term<select value={termId ?? ""} onChange={(e) => setTermId(Number(e.target.value))}>{terms?.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}</select></label>}
          <button onClick={() => api.download(`/reports/${id}/csv${q}`, `${id}.csv`)}>Download CSV</button>
        </div>
        {info && <p className="small muted" style={{ margin: "10px 0 0" }}>{info.description}</p>}
      </section>
      <ErrorBox error={error} />
      <section className="card" aria-labelledby="report-title">
        <div className="card-head"><h2 id="report-title">{info?.title ?? "Report"}</h2>{report && <span className="small muted" aria-live="polite">{report.rows.length} rows</span>}</div>
        {!report ? <Loading /> : !report.rows.length ? <Empty>No rows.</Empty> : (
          <DataTable label={`${info?.title ?? "Report"} results`}>
            <thead><tr>{report.columns.map((c) => <th key={c} className={typeof report.rows[0][c] === "number" ? "num" : undefined}>{heading(c)}</th>)}</tr></thead>
            <tbody>{report.rows.map((r, i) => (
              <tr key={i}>{report.columns.map((c) => <td key={c} className={typeof r[c] === "number" ? "num" : ""}>{r[c] == null ? "—" : String(r[c])}</td>)}</tr>))}
            </tbody>
          </DataTable>)}
        {report && report.rows.length > 1 && <BarChart report={report} />}
      </section>
    </>
  );
}

/**
 * RPT-05: a simple bar chart of the first label column against the first numeric column. The table above
 * carries the same numbers, so the chart is an image with a one-sentence summary for screen readers.
 */
function BarChart({ report }: { report: Report }) {
  const label = report.columns.find((c) => typeof report.rows[0][c] === "string");
  const value = report.columns.find((c) => c !== label && report.rows.every((r) => r[c] == null || typeof r[c] === "number"));
  if (!label || !value) return null;
  const rows = report.rows.slice(0, 20).map((r) => ({ k: String(r[label]), v: Number(r[value] ?? 0) }));
  const max = Math.max(1, ...rows.map((r) => r.v));
  const barH = 22, gap = 6, left = 120, width = 640, chartW = width - left - 50;
  const height = rows.length * (barH + gap) + 10;
  const top = [...rows].sort((a, b) => b.v - a.v)[0];
  return (
    <figure style={{ margin: "16px 0 0" }}>
      <figcaption className="small muted">{heading(value)} by {heading(label)}</figcaption>
      <svg className="chart" viewBox={`0 0 ${width} ${height}`} role="img"
        aria-label={`Bar chart of ${heading(value)} by ${heading(label)}. Highest: ${top.k} with ${top.v}. The table above lists every value.`}>
        {rows.map((r, i) => {
          const y = 5 + i * (barH + gap);
          const w = Math.max(2, (r.v / max) * chartW);
          return (
            <g key={i}>
              <text x={left - 8} y={y + barH / 2 + 4} textAnchor="end">{r.k.length > 16 ? r.k.slice(0, 15) + "…" : r.k}</text>
              <rect className="bar-rect" x={left} y={y} width={w} height={barH} rx={4} />
              <text x={left + w + 6} y={y + barH / 2 + 4}>{r.v}</text>
            </g>);
        })}
      </svg>
    </figure>
  );
}
