import { useState, type FormEvent } from "react";
import { api, fmtDate, fmtDateTime, money, type Account, type Hold, type MyAppointment, type OverrideReq, type Section, type Term } from "../api";
import { useLoad } from "../hooks";
import { Badge, DataTable, Empty, ErrorBox, Loading, Notice, PageHead, TabPanel, Tabs } from "../components/ui";
import Icon from "../components/Icon";

const HOLD_LABEL: Record<string, string> = { FINANCIAL: "Financial", ADVISING: "Advising", DOCUMENTS: "Documents", CONDUCT: "Conduct", REGISTRAR: "Registrar" };
const OVR_TONE: Record<string, string> = { PENDING: "warn", APPROVED: "ok", DENIED: "bad", USED: "grey", CANCELLED: "grey" };

/** Student self-service: holds and registration time, permission requests, account, official documents, calendar feed. */
export default function Records() {
  const [tab, setTab] = useState("status");
  const tabs = [{ id: "status", label: "Holds & registration" }, { id: "overrides", label: "Permission requests" },
    { id: "account", label: "Account" }, { id: "documents", label: "Documents" }];
  return (
    <>
      <PageHead title="Account & records" subtitle="Holds, registration time, permission requests, fees and official documents." />
      <Tabs id="rec" label="Record sections" tabs={tabs} value={tab} onChange={setTab} />
      <TabPanel id="rec" value={tab}>
        {tab === "status" && <Status />}
        {tab === "overrides" && <Overrides />}
        {tab === "account" && <AccountView path="/account/me" />}
        {tab === "documents" && <Documents />}
      </TabPanel>
    </>
  );
}

function Status() {
  const [holds] = useLoad(() => api.get<Hold[]>("/holds/me"));
  const [appts] = useLoad(() => api.get<MyAppointment[]>("/appointments/me"));
  return (
    <div className="stack">
      <section className="card" aria-labelledby="holds-title">
        <h2 id="holds-title">Holds on your record</h2>
        {!holds ? <Loading /> : !holds.length ? <Empty>No holds. You are clear to register.</Empty> : (
          <ul className="list">{holds.map((h) => (
            <li key={h.id} className="list-row">
              <div className="grow"><b>{HOLD_LABEL[h.holdType] ?? h.holdType} hold</b> {h.blocksEnrollment && <Badge value="Blocks enrollment" tone="bad" />}
                <div className="small">{h.reason}</div>
                <div className="small muted">Placed {fmtDate(h.placedAt)}{h.placedBy && <> by {h.placedBy}</>}</div></div>
            </li>))}
          </ul>)}
      </section>
      <section className="card" aria-labelledby="appt-title">
        <h2 id="appt-title">Your enrollment appointments</h2>
        <p className="small muted" style={{ marginTop: 0 }}>Students with more units earned register first.</p>
        {!appts ? <Loading /> : !appts.length ? <Empty>No appointment times have been published.</Empty> : (
          <ul className="list">{appts.map((a) => (
            <li key={a.termId} className="list-row">
              <div className="grow"><b>{a.termName}</b><div className="small muted">Opens {fmtDateTime(a.opensAt)}</div></div>
              <Badge value={a.open ? "Open now" : "Not open yet"} tone={a.open ? "ok" : "grey"} />
            </li>))}
          </ul>)}
      </section>
    </div>
  );
}

function Overrides() {
  const [list, error, reload] = useLoad(() => api.get<OverrideReq[]>("/overrides/me"));
  const [terms] = useLoad(() => api.get<Term[]>("/catalog/terms"));
  const term = terms?.find((t) => t.enrollmentOpenNow) ?? terms?.find((t) => t.current);
  const [sections] = useLoad(() => (term ? api.get<Section[]>(`/catalog/terms/${term.id}/sections`) : Promise.resolve([] as Section[])), [term?.id]);
  const [f, setF] = useState({ sectionId: "", overrideType: "PREREQUISITE", reason: "" });
  const [err, setErr] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const submit = async (e: FormEvent) => {
    e.preventDefault(); setErr(null); setDone(null);
    try {
      await api.post("/overrides", { sectionId: Number(f.sectionId), overrideType: f.overrideType, reason: f.reason });
      setDone("Request sent to the instructor."); setF({ ...f, reason: "" }); reload();
    } catch (x) { setErr(x); }
  };
  return (
    <div className="stack">
      <section className="card" aria-labelledby="ovr-new">
        <h2 id="ovr-new">Ask for permission</h2>
        <p className="small muted" style={{ marginTop: 0 }}>If a class is full or you are missing a prerequisite, the instructor can let you in. An approval can be used once and expires after a week.</p>
        <ErrorBox error={err} /><Notice>{done}</Notice>
        <form className="stack" onSubmit={submit}>
          <div className="grid g2">
            <label>Class
              <select value={f.sectionId} onChange={(e) => setF({ ...f, sectionId: e.target.value })} required>
                <option value="">Choose…</option>
                {sections?.map((s) => <option key={s.id} value={s.id}>{s.label} · {s.courseTitle}</option>)}
              </select></label>
            <label>Type of permission
              <select value={f.overrideType} onChange={(e) => setF({ ...f, overrideType: e.target.value })}>
                <option value="PREREQUISITE">Prerequisite waiver</option>
                <option value="CAPACITY">Seat in a full class</option>
              </select></label>
          </div>
          <label>Why do you need it? <span className="small muted">(at least 10 characters)</span>
            <textarea rows={3} value={f.reason} onChange={(e) => setF({ ...f, reason: e.target.value })} required minLength={10} maxLength={1000} /></label>
          <div className="form-actions"><button className="primary">Send request</button></div>
        </form>
      </section>
      <section className="card" aria-labelledby="ovr-list">
        <h2 id="ovr-list">Your requests</h2>
        <ErrorBox error={error} />
        {!list ? <Loading /> : !list.length ? <Empty>No requests yet.</Empty> : (
          <DataTable label="Your permission requests">
            <thead><tr><th>Class</th><th>Type</th><th>Status</th><th>Decision</th><th><span className="sr-only">Actions</span></th></tr></thead>
            <tbody>{list.map((o) => (
              <tr key={o.id}><td>{o.section}</td><td>{o.overrideType === "CAPACITY" ? "Seat" : "Prerequisite"}</td>
                <td><Badge value={o.status} tone={OVR_TONE[o.status]} /></td>
                <td className="small">{o.decidedBy && <>{o.decidedBy}{o.decisionNote && <>: {o.decisionNote}</>}</>}{o.expiresOn && o.status === "APPROVED" && <> · use by {fmtDate(o.expiresOn)}</>}</td>
                <td>{o.status === "PENDING" && <button className="small" onClick={async () => { await api.post(`/overrides/${o.id}/cancel`); reload(); }}>
                  Cancel<span className="sr-only"> request for {o.section}</span></button>}</td></tr>))}
            </tbody>
          </DataTable>)}
      </section>
    </div>
  );
}

/** Ledger view, shared with the registrar's finance page. */
export function AccountView({ path }: { path: string }) {
  const [acc, error] = useLoad(() => api.get<Account>(path), [path]);
  if (error) return <ErrorBox error={error} />;
  if (!acc) return <Loading />;
  return (
    <div className="stack">
      <section className="grid g3" aria-label="Balance">
        <div className="card stat"><div className="label">Balance</div><div className="value">{money(acc.balance)}</div></div>
        <div className="card stat"><div className="label">Past due</div><div className="value" style={{ color: acc.pastDue > 0 ? "var(--bad)" : undefined }}>{money(acc.pastDue)}</div></div>
        <div className="card stat"><div className="label">Next due date</div><div className="value">{acc.nextDueDate ? fmtDate(acc.nextDueDate) : "—"}</div></div>
      </section>
      <section className="card" aria-labelledby="ledger-title">
        <h2 id="ledger-title">Charges and payments</h2>
        {!acc.entries.length ? <Empty>No charges yet.</Empty> : (
          <DataTable label="Ledger entries">
            <thead><tr><th>Date</th><th>Term</th><th>Description</th><th>Due</th><th className="num">Amount</th></tr></thead>
            <tbody>{acc.entries.map((e) => (
              <tr key={e.id}><td>{fmtDate(e.createdAt)}</td><td>{e.termCode ?? ""}</td><td>{e.description} <span className="small muted">({e.kind.toLowerCase()})</span></td>
                <td>{e.dueDate ? fmtDate(e.dueDate) : ""}</td><td className="num">{money(e.amount)}</td></tr>))}
            </tbody>
          </DataTable>)}
        <p className="small muted">Tuition is recalculated automatically when you add or drop classes. Payments are recorded by the bursar’s office.</p>
      </section>
    </div>
  );
}

function Documents() {
  const [error, setError] = useState<unknown>(null);
  const get = (path: string, name: string) => api.download(path, name).catch(setError);
  return (
    <div className="stack">
      <ErrorBox error={error} />
      <section className="card" aria-labelledby="docs-title">
        <h2 id="docs-title">Official documents</h2>
        <p className="small muted" style={{ marginTop: 0 }}>PDFs carry a verification code. Anyone can check a code on the public verification page.</p>
        <div className="row">
          <button onClick={() => get("/documents/me/transcript.pdf", "transcript.pdf")}><Icon name="download" size={18} />Transcript (PDF)</button>
          <button onClick={() => get("/documents/me/enrollment-letter.pdf", "enrollment-letter.pdf")}><Icon name="download" size={18} />Enrollment letter (PDF)</button>
          <a href="/verify" target="_blank" rel="noopener">Verification page<span className="sr-only"> (opens in a new tab)</span></a>
        </div>
      </section>
    </div>
  );
}
