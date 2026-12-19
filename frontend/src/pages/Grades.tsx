import { api } from "../api";
import { useLoad } from "../hooks";
import { Badge, Empty } from "../components/ui";

interface Line { enrollmentId: number; courseCode: string; courseTitle: string; units: number; status: string; grade?: string; points?: number }
interface TermRec { termCode: string; termName: string; courses: Line[]; unitsAttempted: number; unitsEarned: number; termGpa?: number }
interface Transcript { studentNumber: string; studentName: string; program?: string; status: string; terms: TermRec[]; unitsAttempted: number; unitsEarned: number; cumulativeGpa?: number }

export default function Grades() {
  const [t] = useLoad(() => api.get<Transcript>("/grades/transcript"));
  if (!t) return null;
  return (
    <>
      <div className="pagehead">
        <div><h1>Unofficial transcript</h1><div className="muted">{t.studentName} · {t.studentNumber} · {t.program}</div></div>
        <Badge value={t.status} />
      </div>
      <div className="grid g3" style={{ marginBottom: 16 }}>
        <div className="card stat"><div className="label">Cumulative GPA</div><div className="value">{t.cumulativeGpa?.toFixed(2) ?? "—"}</div></div>
        <div className="card stat"><div className="label">Units attempted</div><div className="value">{t.unitsAttempted}</div></div>
        <div className="card stat"><div className="label">Units earned</div><div className="value">{t.unitsEarned}</div></div>
      </div>
      {t.terms.length === 0 && <Empty>No academic history yet.</Empty>}
      <div className="stack">{t.terms.map((term) => (
        <div className="card" key={term.termCode}>
          <div className="row"><h2 className="grow">{term.termName}</h2>
            {term.termGpa != null && <span className="muted">Term GPA <b>{term.termGpa.toFixed(2)}</b> · {term.unitsEarned} units earned</span>}</div>
          <table>
            <thead><tr><th>Course</th><th>Title</th><th className="num">Units</th><th>Grade</th><th className="num">Points</th></tr></thead>
            <tbody>{term.courses.map((c) => (
              <tr key={c.enrollmentId}><td>{c.courseCode}</td><td>{c.courseTitle}</td><td className="num">{c.units}</td>
                <td>{c.grade ? <b>{c.grade}</b> : <Badge value="IN PROGRESS" tone="grey" />}</td>
                <td className="num">{c.points != null ? c.points.toFixed(2) : ""}</td></tr>))}
            </tbody>
          </table>
        </div>))}
      </div>
    </>
  );
}
