import { useEffect, useRef, useState, type FormEvent } from "react";
import { useNavigate, useParams, useSearchParams } from "react-router-dom";
import { api, fmtDateTime } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { Empty, ErrorBox } from "../components/ui";

interface Convo { id: number; subject: string; participants: { userId: number; name: string; role: string }[]; lastMessage: string; updatedAt: string; unread: number }
interface Msg { id: number; senderName: string; body: string; sentAt: string; mine: boolean }
interface Contact { userId: number; name: string; role: string; context?: string; sectionId?: number }

export default function Messages() {
  const { user } = useAuth();
  const id = useParams().id ? Number(useParams().id) : null;
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const [convos, , reloadConvos] = useLoad(() => api.get<Convo[]>("/conversations"));
  const [composing, setComposing] = useState(params.has("to"));

  useEffect(() => { const t = setInterval(reloadConvos, 10_000); return () => clearInterval(t); }, [reloadConvos]);

  return (
    <>
      <div className="pagehead"><h1>Messages</h1><button className="primary" onClick={() => { setComposing(true); navigate("/messages"); }}>New message</button></div>
      <div className="split">
        <div className="card" style={{ padding: 8 }}>
          {!convos?.length && <Empty>No conversations yet.</Empty>}
          {convos?.map((c) => {
            const other = c.participants.filter((p) => p.userId !== user!.id).map((p) => p.name).join(", ");
            return (
              <div key={c.id} className={`convo ${c.id === id ? "on" : ""}`} onClick={() => { setComposing(false); navigate(`/messages/${c.id}`); }}>
                <div className="row"><b className="grow">{other}</b>{c.unread > 0 && <span className="badge warn">{c.unread}</span>}</div>
                <div className="small">{c.subject}</div>
                <div className="small muted" style={{ whiteSpace: "nowrap", overflow: "hidden", textOverflow: "ellipsis" }}>{c.lastMessage}</div>
              </div>);
          })}
        </div>
        <div className="card">
          {composing ? <Compose to={params.get("to")} section={params.get("section")} onSent={(cid) => { setComposing(false); reloadConvos(); navigate(`/messages/${cid}`); }} />
            : id ? <Thread id={id} onRead={reloadConvos} subject={convos?.find((c) => c.id === id)?.subject} />
            : <Empty>Pick a conversation, or start a new one.</Empty>}
        </div>
      </div>
    </>
  );
}

function Thread({ id, subject, onRead }: { id: number; subject?: string; onRead: () => void }) {
  const [msgs, error, reload] = useLoad(() => api.get<Msg[]>(`/conversations/${id}/messages`), [id]);
  const [body, setBody] = useState("");
  const end = useRef<HTMLDivElement>(null);
  useEffect(() => { end.current?.scrollIntoView(); if (msgs) onRead(); }, [msgs]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { const t = setInterval(reload, 5_000); return () => clearInterval(t); }, [reload]);
  const send = async (e: FormEvent) => {
    e.preventDefault();
    if (!body.trim()) return;
    await api.post(`/conversations/${id}/messages`, { body }); setBody(""); reload();
  };
  return (
    <div className="chat">
      <h2>{subject}</h2><ErrorBox error={error} />
      <div className="log">
        {msgs?.map((m) => (
          <div key={m.id} className={`bubble ${m.mine ? "me" : "them"}`}>{m.body}<div className="meta">{m.mine ? "You" : m.senderName} · {fmtDateTime(m.sentAt)}</div></div>))}
        <div ref={end} />
      </div>
      <form onSubmit={send}><input value={body} onChange={(e) => setBody(e.target.value)} placeholder="Write a message…" /><button className="primary">Send</button></form>
    </div>
  );
}

function Compose({ to, section, onSent }: { to: string | null; section: string | null; onSent: (id: number) => void }) {
  const [contacts] = useLoad(() => api.get<Contact[]>("/conversations/contacts"));
  const [f, setF] = useState({ recipient: to ?? "", subject: "", body: "" });
  const [error, setError] = useState<unknown>(null);
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const c = contacts?.find((x) => String(x.userId) === f.recipient);
    try {
      const convo = await api.post<{ id: number }>("/conversations", { recipientUserId: Number(f.recipient), subject: f.subject,
        body: f.body, sectionId: section ? Number(section) : c?.sectionId ?? null });
      onSent(convo.id);
    } catch (err) { setError(err); }
  };
  return (
    <form onSubmit={submit}>
      <h2>New message</h2><ErrorBox error={error} />
      <label>To<select value={f.recipient} onChange={(e) => setF({ ...f, recipient: e.target.value })} required>
        <option value="">Choose…</option>
        {contacts?.map((c) => <option key={c.userId} value={c.userId}>{c.name}{c.context ? ` — ${c.context}` : ""}</option>)}
      </select></label>
      <label>Subject<input value={f.subject} onChange={(e) => setF({ ...f, subject: e.target.value })} required /></label>
      <label>Message<textarea value={f.body} onChange={(e) => setF({ ...f, body: e.target.value })} required /></label>
      <button className="primary">Send</button>
    </form>
  );
}
