import { useEffect, useRef, useState, type FormEvent } from "react";
import { api } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { ErrorBox, Markdownish } from "../components/ui";

interface Turn { role: "user" | "assistant"; content: string; createdAt?: string; source?: string }

const SUGGESTIONS: Record<string, string[]> = {
  STUDENT: ["What should I focus on this week?", "Make me a study plan for my next exam", "Which deadlines am I at risk of missing?", "Draft a polite email asking my professor for an extension"],
  PROFESSOR: ["What do I need to grade?", "Summarise my week", "Draft an announcement reminding students about the next deadline"],
  ADMIN: ["Which sections have the most waitlist demand?", "Summarise enrollment status"],
};

export default function Assistant() {
  const { user } = useAuth();
  const [status] = useLoad(() => api.get<{ enabled: boolean; model: string }>("/ai/status"));
  const [history, , , setHistory] = useLoad(() => api.get<Turn[]>("/ai/history"));
  const [text, setText] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const end = useRef<HTMLDivElement>(null);
  useEffect(() => { end.current?.scrollIntoView({ behavior: "smooth" }); }, [history, busy]);

  const ask = async (message: string) => {
    if (!message.trim() || busy) return;
    setError(null); setBusy(true); setText("");
    setHistory([...(history ?? []), { role: "user", content: message }]);
    try {
      const reply = await api.post<{ content: string; source: string }>("/ai/chat", { message });
      setHistory((h) => [...(h ?? []), { role: "assistant", content: reply.content, source: reply.source }]);
    } catch (e) { setError(e); }
    finally { setBusy(false); }
  };
  const submit = (e: FormEvent) => { e.preventDefault(); ask(text); };

  return (
    <>
      <div className="pagehead">
        <div><h1>AI assistant</h1>
          <div className="muted small">Sees your own classes, deadlines and grades. It can advise but never changes anything.
            {status && <> · {status.enabled ? <>Powered by Claude (<code>{status.model}</code>)</> : "Offline mode"}</>}</div></div>
        <button onClick={async () => { await api.del("/ai/history"); setHistory([]); }}>Clear chat</button>
      </div>
      <div className="card chat">
        <div className="log">
          {history?.length === 0 && <div className="muted">Ask anything about your coursework. Try one of these:</div>}
          {history?.map((t, i) => (
            <div key={i} className={`bubble ${t.role === "user" ? "me" : "them"}`}>
              {t.role === "assistant" ? <Markdownish text={t.content} /> : t.content}
              {t.source === "offline" && <div className="meta">offline summary</div>}
            </div>))}
          {busy && <div className="bubble them muted">Thinking…</div>}
          <div ref={end} />
        </div>
        <ErrorBox error={error} />
        <div className="chips">{SUGGESTIONS[user!.role].map((s) => <button key={s} onClick={() => ask(s)} disabled={busy}>{s}</button>)}</div>
        <form onSubmit={submit}>
          <input value={text} onChange={(e) => setText(e.target.value)} placeholder="Ask the assistant…" disabled={busy} />
          <button className="primary" disabled={busy || !text.trim()}>Send</button>
        </form>
      </div>
    </>
  );
}
