import { useEffect, useRef, useState, type FormEvent } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { api, fmtDateTime } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { Empty, ErrorBox, Loading, PageHead } from "../components/ui";
import Icon from "../components/Icon";

interface Convo { id: number; subject: string; participants: { userId: number; name: string; role: string }[]; lastMessage: string; updatedAt: string; unread: number }
interface Msg { id: number; senderName: string; body: string; sentAt: string; mine: boolean }
interface Contact { userId: number; name: string; role: string; context?: string; sectionId?: number }

export default function Messages() {
  const { user } = useAuth();
  const params = useParams();
  const id = params.id ? Number(params.id) : null;
  const [search] = useSearchParams();
  const navigate = useNavigate();
  const [convos, , reloadConvos] = useLoad(() => api.get<Convo[]>("/conversations"));
  const [composing, setComposing] = useState(search.has("to"));

  useEffect(() => { const t = setInterval(reloadConvos, 10_000); return () => clearInterval(t); }, [reloadConvos]);
  useEffect(() => { if (id) setComposing(false); }, [id]);

  const hasDetail = composing || id != null;
  const back = () => { setComposing(false); navigate("/messages"); };

  return (
    <>
      <PageHead title="Messages" subtitle="Conversations with your professors and students"
        actions={<button className="primary" onClick={() => { setComposing(true); navigate("/messages"); }}><Icon name="plus" size={18} />New message</button>} />
      <div className={`split ${hasDetail ? "has-detail" : ""}`}>
        <nav className="card convo-list" aria-label="Conversations">
          {!convos ? <Loading /> : !convos.length ? <Empty>No conversations yet.</Empty> : (
            <ul>{convos.map((c) => {
              const other = c.participants.filter((p) => p.userId !== user!.id).map((p) => p.name).join(", ");
              return (
                <li key={c.id}>
                  <Link to={`/messages/${c.id}`} className="convo" aria-current={c.id === id ? "page" : undefined}>
                    <span className="row"><b className="grow">{other}</b>
                      {c.unread > 0 && <span className="badge warn">{c.unread}<span className="sr-only"> unread</span></span>}</span>
                    <span className="small" style={{ display: "block" }}>{c.subject}</span>
                    <span className="small muted preview" style={{ display: "block" }}>{c.lastMessage}</span>
                  </Link>
                </li>);
            })}</ul>)}
        </nav>
        <section className="card detail" aria-label={composing ? "New message" : "Conversation"}>
          {hasDetail && <button className="back-btn" onClick={back}><Icon name="back" size={18} />All conversations</button>}
          {composing ? <Compose to={search.get("to")} section={search.get("section")} onSent={(cid) => { setComposing(false); reloadConvos(); navigate(`/messages/${cid}`); }} />
            : id ? <Thread id={id} onRead={reloadConvos} subject={convos?.find((c) => c.id === id)?.subject} />
            : <Empty>Pick a conversation, or start a new one.</Empty>}
        </section>
      </div>
    </>
  );
}

function Thread({ id, subject, onRead }: { id: number; subject?: string; onRead: () => void }) {
  const [msgs, error, reload] = useLoad(() => api.get<Msg[]>(`/conversations/${id}/messages`), [id]);
  const [body, setBody] = useState("");
  const [sendError, setSendError] = useState<unknown>(null);
  const log = useRef<HTMLDivElement>(null);
  const count = msgs?.length ?? 0;
  useEffect(() => { if (log.current) log.current.scrollTop = log.current.scrollHeight; if (msgs) onRead(); }, [count]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { const t = setInterval(reload, 5_000); return () => clearInterval(t); }, [reload]);
  const send = async (e: FormEvent) => {
    e.preventDefault();
    if (!body.trim()) return;
    setSendError(null);
    try { await api.post(`/conversations/${id}/messages`, { body }); setBody(""); reload(); } catch (err) { setSendError(err); }
  };
  return (
    <div className="chat">
      <h2>{subject ?? "Conversation"}</h2><ErrorBox error={error ?? sendError} />
      <div className="log" ref={log} role="log" aria-live="polite" aria-label="Messages" tabIndex={0}>
        {!msgs ? <Loading /> : msgs.map((m) => (
          <div key={m.id} className={`bubble ${m.mine ? "me" : "them"}`}>
            <span className="sr-only">{m.mine ? "You" : m.senderName} said: </span>{m.body}
            <div className="meta" aria-hidden="true">{m.mine ? "You" : m.senderName} · {fmtDateTime(m.sentAt)}</div>
            <span className="sr-only">, {fmtDateTime(m.sentAt)}</span>
          </div>))}
      </div>
      <form className="composer" onSubmit={send}>
        <label className="grow" style={{ margin: 0 }}><span className="sr-only">Write a message</span>
          <input value={body} onChange={(e) => setBody(e.target.value)} placeholder="Write a message…" /></label>
        <button className="primary" disabled={!body.trim()}><Icon name="send" size={18} />Send</button>
      </form>
    </div>
  );
}

function Compose({ to, section, onSent }: { to: string | null; section: string | null; onSent: (id: number) => void }) {
  const [contacts] = useLoad(() => api.get<Contact[]>("/conversations/contacts"));
  const [f, setF] = useState({ recipient: to ?? "", subject: "", body: "" });
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const submit = async (e: FormEvent) => {
    e.preventDefault(); setBusy(true); setError(null);
    const c = contacts?.find((x) => String(x.userId) === f.recipient);
    try {
      const convo = await api.post<{ id: number }>("/conversations", { recipientUserId: Number(f.recipient), subject: f.subject,
        body: f.body, sectionId: section ? Number(section) : c?.sectionId ?? null });
      onSent(convo.id);
    } catch (err) { setError(err); }
    finally { setBusy(false); }
  };
  return (
    <form onSubmit={submit}>
      <h2>New message</h2><ErrorBox error={error} />
      <label>To<select value={f.recipient} onChange={(e) => setF({ ...f, recipient: e.target.value })} required>
        <option value="">Choose a recipient…</option>
        {contacts?.map((c) => <option key={c.userId} value={c.userId}>{c.name}{c.context ? ` — ${c.context}` : ""}</option>)}
      </select></label>
      <label>Subject<input value={f.subject} onChange={(e) => setF({ ...f, subject: e.target.value })} required /></label>
      <label>Message<textarea value={f.body} onChange={(e) => setF({ ...f, body: e.target.value })} required /></label>
      <button className="primary" disabled={busy}><Icon name="send" size={18} />{busy ? "Sending…" : "Send"}</button>
    </form>
  );
}
