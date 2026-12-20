import { useEffect, useRef, useState, type FormEvent } from "react";
import { api, type Suggestion } from "../api";
import { useAuth } from "../auth";
import { useT } from "../i18n";
import { useLoad } from "../hooks";
import { ErrorBox, Markdownish, Notice, PageHead } from "../components/ui";
import Icon from "../components/Icon";

interface Turn { role: "user" | "assistant"; content: string; createdAt?: string; source?: string; suggestions?: Suggestion[] }
interface Reply { content: string; source: string; suggestions: Suggestion[] }

const SUGGESTIONS: Record<string, string[]> = {
  STUDENT: ["What should I focus on this week?", "How close am I to graduating?", "Build me a timetable for CS301 and BUS510", "Make me a study plan for my next exam"],
  PROFESSOR: ["What do I need to grade?", "Summarise my week", "Find courses about statistics", "Draft an announcement reminding students about the next deadline"],
  ADVISOR: ["Which of my advisees need attention?", "Summarise my advisees' plans", "Find courses about data"],
  ADMIN: ["Which sections have the most waitlist demand?", "Summarise enrollment status", "Find courses about algorithms"],
};

export default function Assistant() {
  const { user } = useAuth();
  const { t } = useT();
  const [status] = useLoad(() => api.get<{ enabled: boolean; model: string }>("/ai/status"));
  const [history, , , setHistory] = useLoad(() => api.get<Turn[]>("/ai/history"));
  const [text, setText] = useState("");
  const [busy, setBusy] = useState(false);
  const [streaming, setStreaming] = useState("");
  const [error, setError] = useState<unknown>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const log = useRef<HTMLDivElement>(null);
  const input = useRef<HTMLInputElement>(null);
  useEffect(() => { if (log.current) log.current.scrollTop = log.current.scrollHeight; }, [history, busy, streaming]);

  /** AI-06: the answer streams in as it is written; the finished reply (with any buttons) replaces it. */
  const ask = async (message: string) => {
    if (!message.trim() || busy) return;
    setError(null); setNotice(null); setBusy(true); setText(""); setStreaming("");
    setHistory([...(history ?? []), { role: "user", content: message }]);
    let reply: Reply | null = null;
    try {
      await api.stream("/ai/chat/stream", { message }, (name, data) => {
        if (name === "delta") setStreaming((s) => s + (data as { text: string }).text);
        else if (name === "reply") reply = data as Reply;
        else if (name === "error") throw new Error((data as { message: string }).message);
      });
      const r = reply as Reply | null;
      if (!r) throw new Error("The assistant stopped before answering. Try again.");
      setHistory((h) => [...(h ?? []), { role: "assistant", content: r.content, source: r.source, suggestions: r.suggestions }]);
    } catch (e) { setError(e); }
    finally { setStreaming(""); setBusy(false); input.current?.focus(); }
  };

  /** AI-05: a suggested action runs only when the user presses it, through the normal API and its rules. */
  const act = async (s: Suggestion) => {
    setError(null); setNotice(null);
    try {
      if (s.kind === "ENROLL") {
        if (!confirm(`${s.label}?`)) return;
        const done: string[] = [];
        for (const id of s.sectionIds ?? []) {
          const r = await api.post<{ sectionLabel: string; status: string }>("/enrollments", { sectionId: id });
          done.push(`${r.sectionLabel} (${r.status.toLowerCase()})`);
        }
        setNotice(`Enrolled: ${done.join(", ")}.`);
      } else {
        await api.post(`/degree/students/${user!.studentId}/plan/items`, { termId: s.termId, courseId: s.courseId });
        setNotice(`${s.label}: done. See Degree progress.`);
      }
    } catch (e) { setError(e); }
  };

  const submit = (e: FormEvent) => { e.preventDefault(); ask(text); };
  const clear = async () => { if (!confirm("Clear the whole chat history?")) return; await api.del("/ai/history"); setHistory([]); };

  return (
    <>
      <PageHead title={t("AI assistant")}
        subtitle={<>Sees your own classes, deadlines and records. It can look things up and suggest actions; you decide whether to take them.
          {status && <> · {status.enabled ? <>Powered by Claude</> : "Offline mode"}</>}</>}
        actions={history && history.length > 0 && <button onClick={clear}>{t("Clear chat")}</button>} />
      <section className="card chat" aria-label="Chat with the assistant">
        <div className="log" ref={log} role="log" aria-live="polite" aria-label="Conversation" tabIndex={0}>
          {history?.length === 0 && <p className="muted" style={{ margin: 0 }}>Ask anything about your coursework, or pick a suggestion below.</p>}
          {history?.map((turn, i) => (
            <div key={i} className={`bubble ${turn.role === "user" ? "me" : "them"}`}>
              <span className="sr-only">{turn.role === "user" ? "You:" : "Assistant:"} </span>
              {turn.role === "assistant" ? <Markdownish text={turn.content} /> : turn.content}
              {turn.suggestions && turn.suggestions.length > 0 && (
                <div className="suggest" role="group" aria-label="Suggested actions">
                  {turn.suggestions.map((s, j) => (
                    <button key={j} type="button" className="small primary" onClick={() => act(s)} title={s.reason}>{s.label}</button>))}
                </div>)}
              {turn.source === "offline" && <div className="meta">Offline answer</div>}
            </div>))}
          {busy && (streaming
            ? <div className="bubble them" aria-busy="true"><Markdownish text={streaming} /></div>
            : <div className="bubble them muted">{t("Thinking…")}</div>)}
        </div>
        <ErrorBox error={error} /><Notice>{notice}</Notice>
        <div className="chips" role="group" aria-label="Suggested questions">
          {(SUGGESTIONS[user!.role] ?? []).map((s) => <button key={s} type="button" className="small" onClick={() => ask(s)} disabled={busy}>{s}</button>)}
        </div>
        <form className="composer" onSubmit={submit}>
          <label className="grow" style={{ margin: 0 }}><span className="sr-only">Ask the assistant</span>
            <input ref={input} value={text} onChange={(e) => setText(e.target.value)} placeholder={t("Ask the assistant…")} disabled={busy} /></label>
          <button className="primary" disabled={busy || !text.trim()}><Icon name="send" size={18} />{t("Send")}</button>
        </form>
      </section>
    </>
  );
}
