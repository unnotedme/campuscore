import { useState } from "react";
import { Link } from "react-router-dom";
import { api, fmtDateTime, type Notification } from "../api";
import { useLoad } from "../hooks";
import { DataTable, Empty, ErrorBox, Loading, Notice, PageHead } from "../components/ui";
import { useLive } from "../live";

export default function Notifications() {
  const [list, , reload] = useLoad(() => api.get<Notification[]>("/notifications"));
  useLive(reload);
  const unread = list?.filter((n) => !n.readAt).length ?? 0;
  return (
    <>
      <PageHead title="Notifications" subtitle={list && (unread ? `${unread} unread` : "You're all caught up")}
        actions={unread > 0 && <button onClick={async () => { await api.post("/notifications/read-all"); reload(); }}>Mark all as read</button>} />
      <section className="card" aria-label="Notifications">
        {!list ? <Loading /> : !list.length ? <Empty>Nothing yet.</Empty> : (
          <ul className="list">{list.map((n) => (
            <li key={n.id} className="list-row">
              {!n.readAt && <span className="badge" aria-hidden="true" style={{ padding: 0, width: 8, height: 8, background: "var(--brand)" }} />}
              <div className="grow" style={{ color: n.readAt ? "var(--muted)" : undefined }}>
                {!n.readAt && <span className="sr-only">Unread: </span>}
                {n.link ? <Link to={n.link} onClick={() => api.post(`/notifications/${n.id}/read`)} style={{ fontWeight: n.readAt ? 500 : 650 }}>{n.title}</Link>
                  : <b>{n.title}</b>}
                <div className="small">{n.body}</div>
                <div className="small muted">{fmtDateTime(n.createdAt)}</div>
              </div>
              {!n.readAt && <button className="small" onClick={async () => { await api.post(`/notifications/${n.id}/read`); reload(); }}
                aria-label={`Mark as read: ${n.title}`}>Mark as read</button>}
            </li>))}
          </ul>)}
      </section>
      <Preferences />
    </>
  );
}

interface Pref { type: string; label: string; inApp: boolean; email: boolean }

/** NTF-04: per type, choose in-app and e-mail. */
function Preferences() {
  const [prefs, error, , setPrefs] = useLoad(() => api.get<Pref[]>("/notifications/preferences"));
  const [err, setErr] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const toggle = async (p: Pref, k: "inApp" | "email") => {
    setErr(null); setDone(null);
    try {
      setPrefs(await api.put<Pref[]>("/notifications/preferences", [{ ...p, [k]: !p[k] }]));
      setDone(`${p.label}: ${k === "inApp" ? "in the app" : "by e-mail"} ${p[k] ? "off" : "on"}.`);
    } catch (x) { setErr(x); }
  };
  return (
    <section className="card" aria-labelledby="pref-h" style={{ marginTop: 16 }}>
      <h2 id="pref-h">Preferences</h2>
      <ErrorBox error={err ?? error} /><Notice>{done}</Notice>
      {!prefs ? <Loading /> : (
        <DataTable label="Notification preferences" stack={false}>
          <thead><tr><th>Type</th><th>In the app</th><th>By e-mail</th></tr></thead>
          <tbody>{prefs.map((p) => (
            <tr key={p.type}><td>{p.label}</td>
              <td><input type="checkbox" style={{ width: "auto", minHeight: 0 }} checked={p.inApp} onChange={() => toggle(p, "inApp")} aria-label={`${p.label} in the app`} /></td>
              <td><input type="checkbox" style={{ width: "auto", minHeight: 0 }} checked={p.email} onChange={() => toggle(p, "email")} aria-label={`${p.label} by e-mail`} /></td></tr>))}
          </tbody>
        </DataTable>)}
    </section>
  );
}
