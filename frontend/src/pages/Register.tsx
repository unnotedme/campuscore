import { useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { api, type Program } from "../api";
import { useAuth } from "../auth";
import { useLoad } from "../hooks";
import { ErrorBox } from "../components/ui";

export default function Register() {
  const { register } = useAuth();
  const [programs] = useLoad(() => api.get<Program[]>("/catalog/programs"));
  const [form, setForm] = useState({ fullName: "", email: "", password: "", dateOfBirth: "", programId: "" });
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const set = (k: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value });
  useEffect(() => { document.title = "Apply · CampusCore"; }, []);

  const submit = async (e: FormEvent) => {
    e.preventDefault(); setBusy(true); setError(null);
    try {
      await register({ ...form, dateOfBirth: form.dateOfBirth || null, programId: form.programId ? Number(form.programId) : null });
    } catch (err) { setError(err); }
    finally { setBusy(false); }
  };

  return (
    <div className="auth">
      <main>
        <form className="card" onSubmit={submit} aria-labelledby="reg-title">
          <h1 id="reg-title" style={{ marginBottom: 6 }}>Apply to CampusCore</h1>
          <p className="muted small">Your application starts in <b>Applicant</b> status. The registrar admits you before you can enroll.</p>
          <ErrorBox error={error} />
          <label>Full name<input name="name" autoComplete="name" value={form.fullName} onChange={set("fullName")} required /></label>
          <label>E-mail<input type="email" name="email" autoComplete="email" value={form.email} onChange={set("email")} required /></label>
          <label>Password
            <input type="password" name="new-password" autoComplete="new-password" minLength={8} value={form.password} onChange={set("password")} required aria-describedby="pw-hint" />
            <span className="hint" id="pw-hint">At least 8 characters.</span>
          </label>
          <label>Date of birth <span className="hint" style={{ display: "inline" }}>(optional)</span>
            <input type="date" name="bday" autoComplete="bday" value={form.dateOfBirth} onChange={set("dateOfBirth")} /></label>
          <label>Intended program
            <select value={form.programId} onChange={set("programId")}>
              <option value="">Undecided</option>
              {programs?.filter((p) => p.active).map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
            </select>
          </label>
          <div className="form-actions"><button className="primary" disabled={busy}>{busy ? "Creating…" : "Create account"}</button><Link to="/login">Back to sign in</Link></div>
        </form>
      </main>
    </div>
  );
}
