import { useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { api } from "../api";
import { useLoad } from "../hooks";
import { Badge, Empty, ErrorBox } from "../components/ui";

interface Item { id: string; title: string; start: string; end?: string; kind: string; detail?: string; link?: string }

const startOfWeek = (d: Date) => { const x = new Date(d); x.setHours(0, 0, 0, 0); x.setDate(x.getDate() - ((x.getDay() + 6) % 7)); return x; };
const time = (iso: string) => new Date(iso).toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit" });

export default function CalendarPage() {
  const [weekStart, setWeekStart] = useState(() => startOfWeek(new Date()));
  const weeks = 2;
  const end = new Date(weekStart.getTime() + weeks * 7 * 86_400_000);
  const [items, error, reload] = useLoad(
    () => api.get<Item[]>(`/calendar?from=${weekStart.toISOString()}&to=${end.toISOString()}`), [weekStart.getTime()]);
  const shift = (w: number) => setWeekStart(new Date(weekStart.getTime() + w * 7 * 86_400_000));

  const byDay = new Map<string, Item[]>();
  for (let i = 0; i < weeks * 7; i++) byDay.set(new Date(weekStart.getTime() + i * 86_400_000).toDateString(), []);
  items?.forEach((it) => byDay.get(new Date(it.start).toDateString())?.push(it));

  return (
    <>
      <div className="pagehead">
        <div><h1>Calendar</h1><div className="muted">Classes, due dates, tests, term dates and your own events</div></div>
        <div className="row"><button onClick={() => shift(-weeks)}>←</button><button onClick={() => setWeekStart(startOfWeek(new Date()))}>Today</button><button onClick={() => shift(weeks)}>→</button></div>
      </div>
      <ErrorBox error={error} />
      <div className="grid" style={{ gridTemplateColumns: "1fr 300px" }}>
        <div>{[...byDay.entries()].map(([day, list]) => (
          <div className="day" key={day}>
            <h3 style={{ color: day === new Date().toDateString() ? "var(--brand)" : undefined }}>
              {new Date(day).toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "short" })}</h3>
            {list.length === 0 ? <div className="small muted" style={{ paddingLeft: 12 }}>—</div> : list.map((it) => (
              <div key={it.id} className={`event ${it.kind}`}>
                <span className="small">{time(it.start)}{it.end && `–${time(it.end)}`}</span>
                <span>{it.link ? <Link to={it.link}>{it.title}</Link> : it.title}{it.detail && <span className="small muted"> · {it.detail}</span>}</span>
                <span className="row"><Badge value={it.kind} tone="grey" />
                  {it.kind === "PERSONAL" && <button className="link danger small" onClick={async () => { await api.del(`/calendar/events/${it.id.slice(1)}`); reload(); }}>remove</button>}</span>
              </div>))}
          </div>))}
        </div>
        <NewEvent onCreated={reload} />
      </div>
    </>
  );
}

function NewEvent({ onCreated }: { onCreated: () => void }) {
  const [f, setF] = useState({ title: "", startsAt: "", endsAt: "", description: "" });
  const [error, setError] = useState<unknown>(null);
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    try {
      await api.post("/calendar/events", { title: f.title, description: f.description || null,
        startsAt: new Date(f.startsAt).toISOString(), endsAt: f.endsAt ? new Date(f.endsAt).toISOString() : null });
      setF({ title: "", startsAt: "", endsAt: "", description: "" }); onCreated();
    } catch (err) { setError(err); }
  };
  return (
    <form className="card" onSubmit={submit} style={{ alignSelf: "start", position: "sticky", top: 16 }}>
      <h2>Add personal event</h2><ErrorBox error={error} />
      <label>Title<input value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} required /></label>
      <label>Starts<input type="datetime-local" value={f.startsAt} onChange={(e) => setF({ ...f, startsAt: e.target.value })} required /></label>
      <label>Ends<input type="datetime-local" value={f.endsAt} onChange={(e) => setF({ ...f, endsAt: e.target.value })} /></label>
      <label>Notes<input value={f.description} onChange={(e) => setF({ ...f, description: e.target.value })} /></label>
      <button className="primary">Add</button>
      {!f.title && <Empty>Study sessions, office hours, reminders…</Empty>}
    </form>
  );
}
