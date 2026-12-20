import { api } from "../api";
import { useLoad } from "../hooks";
import { Badge, DataTable, Empty, Loading, PageHead } from "../components/ui";

interface Line { enrollmentId: number; courseCode: string; courseTitle: string; units: number; status: string; grade?: string; points?: number }
interface TermRec { termCode: string; termName: string; courses: Line[]; unitsAttempted: number; unitsEarned: number; termGpa?: number }
interface Transcript { studentNumber: string; studentName: string; program?: string; status: string; terms: TermRec[]; unitsAttempted: number; unitsEarned: number; cumulativeGpa?: number }

export default function Grades() {
  const [t] = useLoad(() => api.get<Transcript>("/grades/transcript"));
  if (!t) return <><PageHead title="Unofficial transcript" /><Loading /></>;
  return (
    <>
      <PageHead title="Unofficial transcript" subtitle={<>{t.studentName} · {t.studentNumber}{t.program && <> · {t.program}</>}</>} actions={<Badge value={t.status} />} />
      <section aria-label="Totals" className="grid g3" style={{ marginBottom: 16 }}>
        <div className="card stat"><div className="label">Cumulative GPA</div><div className="value">{t.cumulativeGpa?.toFixed(2) ?? "—"}</div></div>
        <div className="card stat"><div className="label">Units attempted</div><div className="value">{t.unitsAttempted}</div></div>
        <div className="card stat"><div className="label">Units earned</div><div className="value">{t.unitsEarned}</div></div>
      </section>
      {t.terms.length === 0 && <Empty>No academic history yet.</Empty>}
      <div className="stack">{t.terms.map((term) => (
        <section className="card" key={term.termCode} aria-labelledby={`term-${term.termCode}`}>
          <div className="card-head"><h2 id={`term-${term.termCode}`}>{term.termName}</h2>
            {term.termGpa != null && <span className="muted">Term GPA <b>{term.termGpa.toFixed(2)}</b> · {term.unitsEarned} units earned</span>}</div>
          <DataTable label={`${term.termName} courses`}>
            <thead><tr><th>Course</th><th>Title</th><th className="num">Units</th><th>Grade</th><th className="num">Points</th></tr></thead>
            <tbody>{term.courses.map((c) => (
              <tr key={c.enrollmentId}><td>{c.courseCode}</td><td>{c.courseTitle}</td><td className="num">{c.units}</td>
                <td>{c.grade ? <b>{c.grade}</b> : <Badge value="In progress" tone="grey" />}</td>
                <td className="num">{c.points != null ? c.points.toFixed(2) : ""}</td></tr>))}
            </tbody>
          </DataTable>
        </section>))}
      </div>
    </>
  );
}
