import { useState, type FormEvent } from "react";
import { api, fmtTime, type Course, type Term } from "../api";
import { useLoad } from "../hooks";
import { Badge, Empty, ErrorBox, Loading, Notice, PageHead } from "../components/ui";

interface Slot { sectionId: number; courseId: number; courseCode: string; sectionCode: string; days?: string; start?: string; end?: string; instructor?: string; room?: string; seatsLeft: number; waitlistOnly: boolean }
interface Option { sections: Slot[]; daysOnCampus: number; gapMinutes: number; earliestStart?: string; anyWaitlist: boolean }
interface Result { options: Option[]; combinationsChecked: number; unavailableCourses: string[] }
const DAYS: [string, string][] = [["M", "Mon"], ["T", "Tue"], ["W", "Wed"], ["R", "Thu"], ["F", "Fri"]];

/** SCH-01/02: pick courses, get clash-free timetables ranked by days on campus and gaps; enroll in one click. */
export default function ScheduleBuilder() {
  const [terms] = useLoad(() => api.get<Term[]>("/catalog/terms"));
  const [courses] = useLoad(() => api.get<Course[]>("/catalog/courses"));
  const [termId, setTermId] = useState<string>("");
  const [picked, setPicked] = useState<number[]>([]);
  const [opts, setOpts] = useState({ keepCurrent: true, avoidWaitlist: false });
  const [result, setResult] = useState<Result | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const term = termId || String(terms?.find((t) => t.enrollmentOpenNow)?.id ?? terms?.find((t) => t.current)?.id ?? "");

  const build = async (e: FormEvent) => {
    e.preventDefault(); setBusy(true); setError(null); setNotice(null);
    try { setResult(await api.post<Result>("/schedule-builder", { termId: Number(term), courseIds: picked, limit: 5, ...opts })); }
    catch (x) { setError(x); } finally { setBusy(false); }
  };
  const enroll = async (o: Option, n: number) => {
    if (!confirm(`Enroll in option ${n}: ${o.sections.map((s) => `${s.courseCode}-${s.sectionCode}`).join(", ")}?`)) return;
    setError(null); setNotice(null);
    const done: string[] = [];
    try {
      for (const s of o.sections) {
        const r = await api.post<{ status: string; sectionLabel: string }>("/enrollments", { sectionId: s.sectionId });
        done.push(`${r.sectionLabel} (${r.status.toLowerCase()})`);
      }
      setNotice(`Done: ${done.join(", ")}.`);
    } catch (x) { setError(x); if (done.length) setNotice(`Done before the error: ${done.join(", ")}.`); }
  };

  return (
    <>
      <PageHead title="Schedule builder" subtitle="Choose the courses you want; CampusCore finds timetables without clashes." />
      <form className="card stack" onSubmit={build} aria-label="Courses to schedule">
        <div className="toolbar" style={{ marginBottom: 0 }}>
          <label className="narrow">Term
            <select value={term} onChange={(e) => setTermId(e.target.value)}>
              {terms?.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
            </select></label>
        </div>
        <fieldset style={{ border: 0, padding: 0, margin: 0 }}>
          <legend style={{ fontWeight: 600, marginBottom: 6 }}>Courses <span className="small muted">({picked.length} chosen, up to 8)</span></legend>
          {!courses ? <Loading /> : (
            <div className="chips">{courses.filter((c) => c.active).map((c) => (
              <label key={c.id} className="pill" style={{ margin: 0, fontWeight: 500 }}>
                <input type="checkbox" style={{ width: "auto", minHeight: 0, marginRight: 6 }} checked={picked.includes(c.id)}
                  disabled={!picked.includes(c.id) && picked.length >= 8}
                  onChange={(e) => setPicked(e.target.checked ? [...picked, c.id] : picked.filter((x) => x !== c.id))} />
                {c.code} <span className="small muted">{c.title}</span></label>))}
            </div>)}
        </fieldset>
        <div className="row">
          <label className="row" style={{ margin: 0, fontWeight: 500 }}><input type="checkbox" style={{ width: "auto", minHeight: 0 }} checked={opts.keepCurrent}
            onChange={(e) => setOpts({ ...opts, keepCurrent: e.target.checked })} />Fit around my current classes</label>
          <label className="row" style={{ margin: 0, fontWeight: 500 }}><input type="checkbox" style={{ width: "auto", minHeight: 0 }} checked={opts.avoidWaitlist}
            onChange={(e) => setOpts({ ...opts, avoidWaitlist: e.target.checked })} />Only classes with open seats</label>
          <button className="primary" disabled={busy || !picked.length || !term}>{busy ? "Building…" : "Build timetables"}</button>
        </div>
      </form>
      <div style={{ marginTop: 16 }} className="stack">
        <ErrorBox error={error} /><Notice>{notice}</Notice>
        {result && (
          <section aria-labelledby="opts-title" className="stack">
            <h2 id="opts-title">{result.options.length ? `${result.options.length} best option${result.options.length > 1 ? "s" : ""}` : "No timetable found"}
              <span className="small muted" style={{ fontWeight: 400 }}> · {result.combinationsChecked} combinations checked</span></h2>
            {result.unavailableCourses.length > 0 && <div className="alert info">No usable section for: {result.unavailableCourses.join(", ")}</div>}
            {!result.options.length && <Empty>Every combination clashes with another class or with your current classes.</Empty>}
            {result.options.map((o, i) => (
              <article className="card option-card" key={i} aria-labelledby={`opt-${i}`}>
                <div className="card-head">
                  <h3 id={`opt-${i}`} style={{ margin: 0 }}>Option {i + 1}</h3>
                  <span className="small muted">{o.daysOnCampus} days on campus{opts.keepCurrent && " (with your current classes)"} · {o.gapMinutes} min of gaps{o.earliestStart && <> · starts {fmtTime(o.earliestStart)}</>}</span>
                  {o.anyWaitlist && <Badge value="Includes a waitlist" tone="warn" />}
                </div>
                <ul className="list">{o.sections.map((s) => (
                  <li key={s.sectionId} className="list-row"><div className="grow"><b>{s.courseCode}-{s.sectionCode}</b> {s.days} {fmtTime(s.start)}–{fmtTime(s.end)}
                    <div className="small muted">{s.instructor ?? "Instructor TBA"}{s.room && <> · {s.room}</>} · {s.waitlistOnly ? "waitlist only" : `${s.seatsLeft} seats left`}</div></div></li>))}
                </ul>
                <div className="week" aria-hidden="true">{DAYS.map(([d, label]) => (
                  <div className="wd" key={d}><b>{label}</b>{o.sections.filter((s) => s.days?.includes(d)).map((s) =>
                    <div className="blk" key={s.sectionId}>{fmtTime(s.start)} {s.courseCode}</div>)}</div>))}
                </div>
                <div className="form-actions" style={{ marginTop: 10 }}><button className="primary" onClick={() => enroll(o, i + 1)}>Enroll in option {i + 1}</button></div>
              </article>))}
          </section>)}
      </div>
    </>
  );
}
