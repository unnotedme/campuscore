import { useState, type FormEvent } from "react";
import { api, fmtDate } from "../api";
import { useLoad } from "../hooks";
import { Empty, ErrorBox, Loading, Notice, PageHead } from "../components/ui";

interface Pending { sectionId: number; section: string; courseTitle: string; instructor?: string; closesOn: string }
const SCALE = [1, 2, 3, 4, 5];

/** EVL-01/02: one anonymous evaluation per class while the window is open. */
export default function Evaluations() {
  const [list, error, reload] = useLoad(() => api.get<Pending[]>("/evaluations/pending"));
  const [done, setDone] = useState<string | null>(null);
  return (
    <>
      <PageHead title="Course evaluations" subtitle="Anonymous: your answers are stored without your name. Instructors see results only when at least 3 students have answered." />
      <ErrorBox error={error} /><Notice>{done}</Notice>
      {!list ? <Loading /> : !list.length ? <Empty>No evaluations are open for you right now.</Empty> : (
        <div className="stack">{list.map((p) => <EvalForm key={p.sectionId} p={p} onDone={() => { setDone(`Thank you, your evaluation of ${p.section} was recorded.`); reload(); }} />)}</div>)}
    </>
  );
}

function EvalForm({ p, onDone }: { p: Pending; onDone: () => void }) {
  const [r, setR] = useState<Record<string, number>>({});
  const [comment, setComment] = useState("");
  const [error, setError] = useState<unknown>(null);
  const submit = async (e: FormEvent) => {
    e.preventDefault(); setError(null);
    try { await api.post(`/sections/${p.sectionId}/evaluation`, { ...r, comment: comment || null }); onDone(); } catch (x) { setError(x); }
  };
  const scale = (key: string, legend: string, low: string, high: string) => (
    <fieldset className="rating">
      <legend>{legend} <span className="small muted">(1 = {low}, 5 = {high})</span></legend>
      {SCALE.map((n) => (
        <label key={n}><input type="radio" name={`${p.sectionId}-${key}`} value={n} required checked={r[key] === n} onChange={() => setR({ ...r, [key]: n })} />{n}</label>))}
    </fieldset>);
  return (
    <form className="card" onSubmit={submit} aria-labelledby={`ev-${p.sectionId}`}>
      <h2 id={`ev-${p.sectionId}`}>{p.section} · {p.courseTitle}</h2>
      <p className="small muted" style={{ marginTop: -6 }}>{p.instructor} · open until {fmtDate(p.closesOn)}</p>
      <ErrorBox error={error} />
      {scale("ratingCourse", "The course overall", "poor", "excellent")}
      {scale("ratingInstructor", "The instructor’s teaching", "poor", "excellent")}
      {scale("ratingWorkload", "The workload", "too light", "too heavy")}
      <label>Comments (optional)<textarea rows={3} maxLength={2000} value={comment} onChange={(e) => setComment(e.target.value)} /></label>
      <div className="form-actions"><button className="primary">Submit evaluation</button></div>
    </form>
  );
}
