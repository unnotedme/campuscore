import { useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { api } from "../api";
import { useLoad } from "../hooks";
import { Badge, ErrorBox, Loading, Notice, PageHead } from "../components/ui";
import Icon from "../components/Icon";

interface Item { id: string; title: string; start: string; end?: string; kind: string; detail?: string; link?: string }

const KIND_LABEL: Record<string, string> = { CLASS: "Class", DEADLINE: "Due", EXAM: "Test", TERM: "Term", PERSONAL: "Personal" };
const startOfWeek = (d: Date) => { const x = new Date(d); x.setHours(0, 0, 0, 0); x.setDate(x.getDate() - ((x.getDay() + 6) % 7)); return x; };
const time = (iso: string) => new Date(iso).toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit" });
const shortDate = (d: Date) => d.toLocaleDateString(undefined, { day: "numeric", month: "short" });

export default function CalendarPage() {
  const [weekStart, setWeekStart] = useState(() => startOfWeek(new Date()));
  const weeks = 2;
  const end = new Date(weekStart.getTime() + weeks * 7 * 86_400_000);
  const [items, error, reload] = useLoad(
    () => api.get<Item[]>(`/calendar?from=${weekStart.toISOString()}&to=${end.toISOString()}`), [weekStart.getTime()]);
  const [flash, setFlash] = useState<string | null>(null);
  const shift = (w: number) => setWeekStart(new Date(weekStart.getTime() + w * 7 * 86_400_000));
  const lastDay = new Date(end.getTime() - 86_400_000);

  const byDay = new Map<string, Item[]>();
  for (let i = 0; i < weeks * 7; i++) byDay.set(new Date(weekStart.getTime() + i * 86_400_000).toDateString(), []);
  items?.forEach((it) => byDay.get(new Date(it.start).toDateString())?.push(it));
  const today = new Date().toDateString();

  const remove = async (it: Item) => {
    if (!confirm(`Remove “${it.title}”?`)) return;
    await api.del(`/calendar/events/${it.id.slice(1)}`); setFlash(`Removed ${it.title}.`); reload();
  };

  return (
    <>
      <PageHead title="Calendar" subtitle="Classes, due dates, tests, term dates and your own events"
        actions={<div className="row" role="group" aria-label="Change dates">
          <button onClick={() => shift(-weeks)} aria-label="Previous two weeks"><Icon name="prev" size={18} /><span className="hide-sm">Previous</span></button>
          <button onClick={() => setWeekStart(startOfWeek(new Date()))}>Today</button>
          <button onClick={() => shift(weeks)} aria-label="Next two weeks"><span className="hide-sm">Next</span><Icon name="next" size={18} /></button>
        </div>} />
      <p className="muted" aria-live="polite" style={{ marginTop: -8 }}>Showing {shortDate(weekStart)} – {shortDate(lastDay)}</p>
      <ErrorBox error={error} /><Notice>{flash}</Notice>
      <div className="cal-layout">
        <div>{!items ? <Loading /> : [...byDay.entries()].map(([day, list]) => (
          <section className="day" key={day} aria-labelledby={`d-${day.replace(/\W/g, "")}`}>
            <h2 id={`d-${day.replace(/\W/g, "")}`} className={day === today ? "today" : undefined}>
              {new Date(day).toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "long" })}
              {day === today && <span className="badge" style={{ marginLeft: 8 }}>Today</span>}</h2>
            {list.length === 0 ? <div className="small muted" style={{ paddingLeft: 14 }}>Nothing scheduled</div> : (
              <ul>{list.map((it) => (
                <li key={it.id} className={`event ${it.kind}`}>
                  <span className="small when">{time(it.start)}{it.end && `–${time(it.end)}`}</span>
                  <span>{it.link ? <Link to={it.link}>{it.title}</Link> : it.title}{it.detail && <span className="small muted"> · {it.detail}</span>}</span>
                  <span className="row" style={{ gap: 6 }}><Badge value={KIND_LABEL[it.kind] ?? it.kind} tone="grey" />
                    {it.kind === "PERSONAL" && <button className="link danger small" onClick={() => remove(it)} aria-label={`Remove ${it.title}`}>Remove</button>}</span>
                </li>))}
              </ul>)}
          </section>))}
        </div>
        <aside className="cal-side stack" aria-label="Add a personal event and subscribe"><NewEvent onCreated={(t) => { setFlash(`Added ${t}.`); reload(); }} /><CalendarFeed /></aside>
      </div>
    </>
  );
}

function NewEvent({ onCreated }: { onCreated: (title: string) => void }) {
  const [f, setF] = useState({ title: "", startsAt: "", endsAt: "", description: "" });
  const [error, setError] = useState<unknown>(null);
  const submit = async (e: FormEvent) => {
    e.preventDefault(); setError(null);
    try {
      await api.post("/calendar/events", { title: f.title, description: f.description || null,
        startsAt: new Date(f.startsAt).toISOString(), endsAt: f.endsAt ? new Date(f.endsAt).toISOString() : null });
      onCreated(f.title);
      setF({ title: "", startsAt: "", endsAt: "", description: "" });
    } catch (err) { setError(err); }
  };
  return (
    <details className="card" open={window.matchMedia("(min-width: 1024px)").matches}>
      <summary><h2 style={{ display: "inline", margin: 0 }}>Add personal event</h2></summary>
      <form onSubmit={submit} style={{ marginTop: 12 }}>
        <ErrorBox error={error} />
        <label>Title<input value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} required placeholder="Study session, office hours…" /></label>
        <label>Starts<input type="datetime-local" value={f.startsAt} onChange={(e) => setF({ ...f, startsAt: e.target.value })} required /></label>
        <label>Ends <span className="hint" style={{ display: "inline" }}>(optional)</span><input type="datetime-local" value={f.endsAt} onChange={(e) => setF({ ...f, endsAt: e.target.value })} /></label>
        <label>Notes <span className="hint" style={{ display: "inline" }}>(optional)</span><input value={f.description} onChange={(e) => setF({ ...f, description: e.target.value })} /></label>
        <button className="primary">Add event</button>
      </form>
    </details>
  );
}

/** CAL-03: a private iCal link for Google Calendar, Outlook or Apple Calendar. */
function CalendarFeed() {
  const [feed, , , setFeed] = useLoad(() => api.get<{ url: string }>("/calendar/feed-url"));
  const [msg, setMsg] = useState<string | null>(null);
  const copy = async () => { await navigator.clipboard.writeText(feed!.url); setMsg("Link copied."); };
  const regenerate = async () => {
    if (!confirm("Make a new link? Calendars using the old link will stop updating.")) return;
    setFeed(await api.post<{ url: string }>("/calendar/feed-url/regenerate")); setMsg("New link created.");
  };
  return (
    <section className="card" aria-labelledby="feed-h">
      <h2 id="feed-h">Subscribe in your calendar app</h2>
      <p className="small muted" style={{ marginTop: 0 }}>Classes, deadlines and tests update automatically. Keep the link private: anyone with it can see your schedule.</p>
      {feed && <p className="mono" style={{ margin: "0 0 8px" }}>{feed.url}</p>}
      <div className="row"><button className="small" onClick={copy} disabled={!feed}>Copy link</button>
        <button className="small" onClick={regenerate}>Make a new link</button></div>
      <Notice>{msg}</Notice>
    </section>
  );
}
