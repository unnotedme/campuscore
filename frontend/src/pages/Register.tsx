import { useState, type FormEvent } from "react";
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
  const set = (k: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value });

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    try {
      await register({ ...form, dateOfBirth: form.dateOfBirth || null, programId: form.programId ? Number(form.programId) : null });
    } catch (err) { setError(err); }
  };

  return (
    <div className="auth">
      <form className="card" onSubmit={submit}>
        <h1>Apply to CampusCore</h1>
        <p className="muted small">Your application starts in <b>Applicant</b> status. The registrar admits you before you can enroll.</p>
        <ErrorBox error={error} />
        <label>Full name<input value={form.fullName} onChange={set("fullName")} required /></label>
        <label>E-mail<input type="email" value={form.email} onChange={set("email")} required /></label>
        <label>Password (8+ characters)<input type="password" minLength={8} value={form.password} onChange={set("password")} required /></label>
        <label>Date of birth<input type="date" value={form.dateOfBirth} onChange={set("dateOfBirth")} /></label>
        <label>Intended program
          <select value={form.programId} onChange={set("programId")}>
            <option value="">Undecided</option>
            {programs?.filter((p) => p.active).map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
          </select>
        </label>
        <div className="row"><button className="primary">Create account</button><Link to="/login">Back to sign in</Link></div>
      </form>
    </div>
  );
}
