import { Link } from "react-router-dom";
import { api, fmtDateTime, type Notification } from "../api";
import { useLoad } from "../hooks";
import { Empty } from "../components/ui";

export default function Notifications() {
  const [list, , reload] = useLoad(() => api.get<Notification[]>("/notifications"));
  return (
    <>
      <div className="pagehead"><h1>Notifications</h1><button onClick={async () => { await api.post("/notifications/read-all"); reload(); }}>Mark all read</button></div>
      <div className="card">
        {!list?.length ? <Empty>Nothing yet.</Empty> : (
          <ul className="list">{list.map((n) => (
            <li key={n.id} className="row" style={{ opacity: n.readAt ? 0.65 : 1 }}>
              <div className="grow">
                {n.link ? <Link to={n.link} onClick={() => api.post(`/notifications/${n.id}/read`)}><b>{n.title}</b></Link> : <b>{n.title}</b>}
                <div className="small muted">{n.body}</div>
              </div>
              <span className="small muted">{fmtDateTime(n.createdAt)}</span>
              {!n.readAt && <button onClick={async () => { await api.post(`/notifications/${n.id}/read`); reload(); }}>Mark read</button>}
            </li>))}
          </ul>)}
      </div>
    </>
  );
}
