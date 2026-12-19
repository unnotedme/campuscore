import { useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { useAuth } from "../auth";
import { ErrorBox } from "../components/ui";

const DEMO = [
  ["Student", "ana@campuscore.edu"], ["Waitlisted student", "david@campuscore.edu"],
  ["Professor", "mchen@campuscore.edu"], ["Registrar", "admin@campuscore.edu"],
];

export default function Login() {
  const { login } = useAuth();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (e?: FormEvent, as?: string) => {
    e?.preventDefault();
    setBusy(true);
    try { await login(as ?? email, as ? "password123" : password); }
    catch (err) { setError(err); }
    finally { setBusy(false); }
  };

  return (
    <div className="auth">
      <form className="card stack" onSubmit={submit}>
        <div><h1>CampusCore</h1><div className="muted">Student Information System</div></div>
        <ErrorBox error={error} />
        <label>E-mail<input type="email" value={email} onChange={(e) => setEmail(e.target.value)} required autoFocus /></label>
        <label>Password<input type="password" value={password} onChange={(e) => setPassword(e.target.value)} required /></label>
        <button className="primary" disabled={busy}>Sign in</button>
        <div className="small muted">New student? <Link to="/register">Apply here</Link></div>
        <div className="demo">
          <div className="small muted" style={{ marginBottom: 6 }}>Demo accounts (password <code>password123</code>):</div>
          <div className="row">{DEMO.map(([label, e]) =>
            <button type="button" key={e} onClick={() => submit(undefined, e)} disabled={busy}>{label}</button>)}</div>
        </div>
      </form>
    </div>
  );
}
