import { useEffect, useState, type FormEvent, type ReactNode } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { api, fmtDateTime } from "../api";
import { useAuth } from "../auth";
import { useT } from "../i18n";
import { ErrorBox, Loading } from "../components/ui";

/** Frame shared by the pages people reach without signing in. */
function AuthCard({ title, children }: { title: string; children: ReactNode }) {
  useEffect(() => { document.title = `${title} · CampusCore`; }, [title]);
  return (
    <div className="auth">
      <main>
        <div className="card stack">
          <div>
            <p className="brand-lg" aria-hidden="true">Campus<span>Core</span></p>
            <h1 style={{ fontSize: "1.2rem", marginTop: 4 }}>{title}</h1>
          </div>
          {children}
        </div>
      </main>
    </div>
  );
}

/** SEC-01: request a reset link. The reply is the same whether or not the address exists. */
export function ForgotPassword() {
  const { t } = useT();
  const [email, setEmail] = useState("");
  const [sent, setSent] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const submit = async (e: FormEvent) => {
    e.preventDefault(); setError(null);
    try { await api.post("/auth/forgot-password", { email }); setSent(true); } catch (x) { setError(x); }
  };
  return (
    <AuthCard title={t("Reset your password")}>
      <ErrorBox error={error} />
      <div role="status">{sent && <div className="alert ok">If an account uses that address, we have e-mailed a link. It works for one hour.</div>}</div>
      {!sent && (
        <form className="stack" onSubmit={submit}>
          <label>{t("E-mail")}<input type="email" autoComplete="username" value={email} onChange={(e) => setEmail(e.target.value)} required autoFocus /></label>
          <button className="primary">{t("Send reset link")}</button>
        </form>)}
      <p className="small auth-links" style={{ margin: 0 }}><Link to="/login">{t("Back to sign in")}</Link></p>
    </AuthCard>
  );
}

export function ResetPassword() {
  const { t } = useT();
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const [password, setPassword] = useState("");
  const [confirm, setConfirm] = useState("");
  const [error, setError] = useState<unknown>(null);
  const [done, setDone] = useState(false);
  const token = params.get("token") ?? "";
  const submit = async (e: FormEvent) => {
    e.preventDefault(); setError(null);
    if (password !== confirm) { setError(new Error("The two passwords do not match.")); return; }
    try { await api.post("/auth/reset-password", { token, password }); setDone(true); setTimeout(() => navigate("/login"), 2500); } catch (x) { setError(x); }
  };
  return (
    <AuthCard title={t("Reset your password")}>
      <ErrorBox error={error} />
      <div role="status">{done && <div className="alert ok">Password changed. Taking you to sign in…</div>}</div>
      {!token && <div className="alert bad" role="alert">This link is incomplete. Ask for a new one.</div>}
      {!done && token && (
        <form className="stack" onSubmit={submit}>
          <label>{t("New password")} <span className="small muted">(at least 8 characters)</span>
            <input type="password" autoComplete="new-password" minLength={8} value={password} onChange={(e) => setPassword(e.target.value)} required autoFocus /></label>
          <label>Repeat the password<input type="password" autoComplete="new-password" minLength={8} value={confirm} onChange={(e) => setConfirm(e.target.value)} required /></label>
          <button className="primary">{t("Set new password")}</button>
        </form>)}
      <p className="small auth-links" style={{ margin: 0 }}><Link to="/forgot-password">Ask for a new link</Link> · <Link to="/login">{t("Back to sign in")}</Link></p>
    </AuthCard>
  );
}

/** SSO-01: the identity provider sends the browser to /sso#token=…; the token never reaches server logs. */
export function SsoLanding() {
  const { acceptToken } = useAuth();
  const navigate = useNavigate();
  const [error, setError] = useState<unknown>(null);
  useEffect(() => {
    const token = new URLSearchParams(location.hash.slice(1)).get("token");
    history.replaceState(null, "", "/sso");
    if (!token) { setError(new Error("Single sign-on did not return a session.")); return; }
    acceptToken(token).then(() => navigate("/", { replace: true })).catch(setError);
  }, [acceptToken, navigate]);
  return (
    <AuthCard title="Signing you in">
      {error ? <><ErrorBox error={error} /><Link to="/login">Back to sign in</Link></> : <Loading label="Finishing single sign-on…" />}
    </AuthCard>
  );
}

interface Verification { code: string; kind: string; issuedAt: string; studentName: string; summary?: string }

/** DOC-02: anyone can check a document's code. */
export function Verify() {
  const { t } = useT();
  const { code: initial } = useParams();
  const navigate = useNavigate();
  const [code, setCode] = useState(initial ?? "");
  const [result, setResult] = useState<Verification | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const check = async (c: string) => {
    setError(null); setResult(null); setBusy(true);
    try { setResult(await api.get<Verification>(`/verify/${encodeURIComponent(c.trim().toUpperCase())}`)); }
    catch { setError(new Error("No document was issued with that code. Check it for typos.")); }
    finally { setBusy(false); }
  };
  useEffect(() => { if (initial) check(initial); }, [initial]); // eslint-disable-line react-hooks/exhaustive-deps
  return (
    <AuthCard title={t("Verify a document")}>
      <p className="small muted" style={{ margin: 0 }}>Enter the code printed at the bottom of a CampusCore transcript or enrollment letter.</p>
      <form className="row" onSubmit={(e) => { e.preventDefault(); navigate(`/verify/${encodeURIComponent(code.trim().toUpperCase())}`); check(code); }}>
        <label className="grow" style={{ margin: 0 }}>Verification code
          <input value={code} onChange={(e) => setCode(e.target.value)} placeholder="ABCD-EFGH" required autoComplete="off" spellCheck={false} /></label>
        <button className="primary" style={{ alignSelf: "flex-end" }} disabled={busy}>Check</button>
      </form>
      <ErrorBox error={error} />
      <div role="status">{result && (
        <div className="alert ok">
          <b>Genuine document.</b> {result.kind === "TRANSCRIPT" ? "Transcript" : "Enrollment letter"} for <b>{result.studentName}</b>, issued {fmtDateTime(result.issuedAt)}.
          {result.summary && <div className="small">{result.summary}</div>}
          <div className="small">Compare these details with the paper or PDF you were given.</div>
        </div>)}</div>
      <p className="small auth-links" style={{ margin: 0 }}><Link to="/login">CampusCore sign in</Link></p>
    </AuthCard>
  );
}
