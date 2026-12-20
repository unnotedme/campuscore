import { useEffect, useState, type FormEvent } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { api, type Lang } from "../api";
import { useAuth } from "../auth";
import { useT } from "../i18n";
import { ErrorBox } from "../components/ui";

const DEMO = [
  ["Student", "ana@campuscore.edu"], ["Waitlisted student", "david@campuscore.edu"],
  ["Professor", "mchen@campuscore.edu"], ["Advisor", "lwong@campuscore.edu"], ["Registrar", "admin@campuscore.edu"],
];

export default function Login() {
  const { login } = useAuth();
  const { t, lang, setLang } = useT();
  const [params] = useSearchParams();
  const [sso, setSso] = useState<{ enabled: boolean; label?: string; loginUrl?: string } | null>(null);
  useEffect(() => { api.get<typeof sso>("/auth/sso").then(setSso).catch(() => {}); }, []);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => { document.title = "Sign in · CampusCore"; }, []);

  const submit = async (e?: FormEvent, as?: string) => {
    e?.preventDefault();
    setBusy(true); setError(null);
    try { await login(as ?? email, as ? "password123" : password); }
    catch (err) { setError(err); }
    finally { setBusy(false); }
  };

  return (
    <div className="auth">
      <main>
        <form className="card stack" onSubmit={submit} aria-labelledby="login-title" noValidate={false}>
          <div>
            <p className="brand-lg" aria-hidden="true">Campus<span>Core</span></p>
            <h1 id="login-title" style={{ fontSize: "1.2rem", marginTop: 4 }}>{t("Sign in to the Student Information System")}</h1>
          </div>
          <ErrorBox error={error} />
          {params.get("sso") === "no-account" && <div className="alert bad" role="alert">Your campus account is not linked to CampusCore yet. Ask the registrar.</div>}
          {sso?.enabled && <><a className="btn primary" href={sso.loginUrl} style={{ textAlign: "center" }}>{sso.label}</a>
            <p className="small muted" style={{ margin: 0, textAlign: "center" }}>or use your CampusCore password</p></>}
          <label>{t("E-mail")}
            <input type="email" name="email" autoComplete="username" value={email} onChange={(e) => setEmail(e.target.value)} required autoFocus />
          </label>
          <label>{t("Password")}
            <input type="password" name="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} required />
          </label>
          <button className="primary" disabled={busy} style={{ width: "100%" }}>{busy ? t("Signing in…") : t("Sign in")}</button>
          <p className="small muted" style={{ margin: 0 }}><Link to="/forgot-password">{t("Forgot your password?")}</Link> · {t("New student?")} <Link to="/register">{t("Apply here")}</Link> · <Link to="/verify">{t("Verify a document")}</Link></p>
          <label className="small row" style={{ margin: 0, fontWeight: 500 }}>{t("Language")}
            <select className="w-auto" value={lang} onChange={(e) => setLang(e.target.value as Lang)}>
              <option value="en" lang="en">English</option><option value="es" lang="es">Español</option></select></label>
          <section className="demo" aria-labelledby="demo-title">
            <h2 id="demo-title" className="small" style={{ margin: "0 0 8px", fontWeight: 600 }}>{t("Try a demo account")}</h2>
            <p className="small muted" style={{ margin: "0 0 8px" }}>Signs in straight away (password <code>password123</code>).</p>
            <div className="row">{DEMO.map(([label, e]) =>
              <button type="button" key={e} onClick={() => submit(undefined, e)} disabled={busy}>{label}</button>)}</div>
          </section>
        </form>
      </main>
    </div>
  );
}
