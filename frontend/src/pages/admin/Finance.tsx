import { useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { api, fmtDate, money, type Term } from "../../api";
import { useLoad } from "../../hooks";
import { Badge, DataTable, Empty, ErrorBox, Loading, Notice, PageHead } from "../../components/ui";

interface Balance { studentId: number; studentNumber: string; studentName: string; balance: number; pastDue: number; financialHold: boolean }
interface Rate { id: number; termId: number; termCode: string; degreeLevel: string; perUnit: number; flatFee: number; dueDate: string }

/** FIN-01…04: tuition rates, assessment, balances and the automatic financial hold. */
export default function Finance() {
  const [balances, bErr, reloadB] = useLoad(() => api.get<Balance[]>("/admin/finance/balances"));
  const [rates, rErr, reloadR] = useLoad(() => api.get<Rate[]>("/admin/finance/rates"));
  const [terms] = useLoad(() => api.get<Term[]>("/catalog/terms"));
  const [settings] = useLoad(() => api.get<{ key: string; value: string }[]>("/settings"));
  const threshold = settings?.find((s) => s.key === "FINANCIAL_HOLD_THRESHOLD")?.value;
  const [f, setF] = useState({ termId: "", degreeLevel: "UNDERGRADUATE", perUnit: "", flatFee: "0", dueDate: "" });
  const [error, setError] = useState<unknown>(null);
  const [done, setDone] = useState<string | null>(null);
  const act = async (p: Promise<unknown>, msg: (r: unknown) => string, after: () => void) => {
    setError(null); setDone(null);
    try { const r = await p; setDone(msg(r)); after(); } catch (x) { setError(x); }
  };
  const saveRate = (e: FormEvent) => {
    e.preventDefault();
    act(api.post("/admin/finance/rates", { termId: Number(f.termId), degreeLevel: f.degreeLevel, perUnit: Number(f.perUnit), flatFee: Number(f.flatFee), dueDate: f.dueDate }),
      () => "Rate saved.", reloadR);
  };
  const owing = balances?.filter((b) => b.balance !== 0) ?? [];
  return (
    <>
      <PageHead title="Finance" subtitle={<>Students owing more than {threshold ? money(Number(threshold)) : "the threshold"} past due get a financial hold automatically (nightly, and whenever a payment is recorded).</>}
        actions={<button onClick={() => act(api.post<{ changed: number }>("/admin/finance/sync-holds"), (r) => `Financial holds checked: ${(r as { changed: number }).changed} changed.`, reloadB)}>Check financial holds now</button>} />
      <ErrorBox error={error ?? bErr ?? rErr} /><Notice>{done}</Notice>
      <section className="card" aria-labelledby="bal-h" style={{ marginBottom: 16 }}>
        <h2 id="bal-h">Balances</h2>
        {!balances ? <Loading /> : !owing.length ? <Empty>No outstanding balances.</Empty> : (
          <DataTable label="Student balances">
            <thead><tr><th>Student</th><th className="num">Balance</th><th className="num">Past due</th><th>Hold</th></tr></thead>
            <tbody>{owing.map((b) => (
              <tr key={b.studentId}><td><Link to={`/advising/${b.studentId}`}>{b.studentName}</Link><div className="small muted">{b.studentNumber}</div></td>
                <td className="num">{money(b.balance)}</td><td className="num">{money(b.pastDue)}</td>
                <td>{b.financialHold ? <Badge value="Financial hold" tone="bad" /> : ""}</td></tr>))}
            </tbody>
          </DataTable>)}
        <p className="small muted">Open a student to record payments, fees or adjustments.</p>
      </section>
      <section className="card" aria-labelledby="rate-h">
        <h2 id="rate-h">Tuition rates</h2>
        {!rates ? <Loading /> : (
          <DataTable label="Rate table">
            <thead><tr><th>Term</th><th>Level</th><th className="num">Per unit</th><th className="num">Flat fee</th><th>Due</th><th><span className="sr-only">Actions</span></th></tr></thead>
            <tbody>{rates.map((r) => (
              <tr key={r.id}><td>{r.termCode}</td><td>{r.degreeLevel.toLowerCase()}</td><td className="num">{money(r.perUnit)}</td><td className="num">{money(r.flatFee)}</td><td>{fmtDate(r.dueDate)}</td>
                <td><button className="small" onClick={() => act(api.post<{ students: number }>(`/admin/finance/assess/${r.termId}`), (x) => `Tuition recalculated for ${(x as { students: number }).students} students in ${r.termCode}.`, reloadB)}>
                  Assess term<span className="sr-only"> {r.termCode}</span></button></td></tr>))}
            </tbody>
          </DataTable>)}
        <form className="toolbar" style={{ marginTop: 14 }} onSubmit={saveRate} aria-label="Add or change a rate">
          <label className="narrow">Term<select value={f.termId} onChange={(e) => setF({ ...f, termId: e.target.value })} required>
            <option value="">Choose…</option>{terms?.map((t) => <option key={t.id} value={t.id}>{t.code}</option>)}</select></label>
          <label className="narrow">Level<select value={f.degreeLevel} onChange={(e) => setF({ ...f, degreeLevel: e.target.value })}>
            <option>UNDERGRADUATE</option><option>GRADUATE</option><option>CERTIFICATE</option></select></label>
          <label className="narrow">Per unit<input type="number" step="0.01" min="0" value={f.perUnit} onChange={(e) => setF({ ...f, perUnit: e.target.value })} required /></label>
          <label className="narrow">Flat fee<input type="number" step="0.01" min="0" value={f.flatFee} onChange={(e) => setF({ ...f, flatFee: e.target.value })} required /></label>
          <label className="narrow">Due date<input type="date" value={f.dueDate} onChange={(e) => setF({ ...f, dueDate: e.target.value })} required /></label>
          <button className="primary">Save rate</button>
        </form>
      </section>
    </>
  );
}
