import { useState } from "react";
import { api } from "../../api";
import { useLoad } from "../../hooks";
import { ErrorBox } from "../../components/ui";

interface Setting { key: string; value: string; valueType: string; description: string; updatedAt: string }

export default function Settings() {
  const [list, , reload] = useLoad(() => api.get<Setting[]>("/settings"));
  const [draft, setDraft] = useState<Record<string, string>>({});
  const [error, setError] = useState<unknown>(null);
  const [saved, setSaved] = useState<string | null>(null);
  const save = async (key: string) => {
    setError(null);
    try { await api.put(`/settings/${key}`, { value: draft[key] }); setSaved(key); reload(); } catch (e) { setError(e); }
  };
  return (
    <>
      <div className="pagehead"><div><h1>System configuration</h1><div className="muted">Business-rule parameters. Changes apply immediately, no redeploy needed.</div></div></div>
      <ErrorBox error={error} />
      <div className="card"><table>
        <thead><tr><th>Setting</th><th>Description</th><th style={{ width: 160 }}>Value</th><th /></tr></thead>
        <tbody>{list?.map((s) => {
          const value = draft[s.key] ?? s.value;
          return (
            <tr key={s.key}><td><code>{s.key}</code></td><td className="small">{s.description}</td>
              <td>{s.valueType === "BOOLEAN"
                ? <select value={value} onChange={(e) => setDraft({ ...draft, [s.key]: e.target.value })}><option>true</option><option>false</option></select>
                : <input value={value} onChange={(e) => setDraft({ ...draft, [s.key]: e.target.value })} />}</td>
              <td>{draft[s.key] !== undefined && draft[s.key] !== s.value ? <button className="primary" onClick={() => save(s.key)}>Save</button>
                : saved === s.key ? <span className="small" style={{ color: "var(--ok)" }}>Saved</span> : null}</td></tr>);
        })}</tbody></table></div>
    </>
  );
}
