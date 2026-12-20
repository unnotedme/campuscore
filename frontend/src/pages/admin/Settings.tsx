import { useState } from "react";
import { api } from "../../api";
import { useLoad } from "../../hooks";
import { DataTable, ErrorBox, Loading, Notice, PageHead } from "../../components/ui";

interface Setting { key: string; value: string; valueType: string; description: string; updatedAt: string }

export default function Settings() {
  const [list, , reload] = useLoad(() => api.get<Setting[]>("/settings"));
  const [draft, setDraft] = useState<Record<string, string>>({});
  const [error, setError] = useState<unknown>(null);
  const [saved, setSaved] = useState<string | null>(null);
  const save = async (key: string) => {
    setError(null); setSaved(null);
    try { await api.put(`/settings/${key}`, { value: draft[key] }); setSaved(`Saved ${key}.`); setDraft(({ [key]: _, ...rest }) => rest); reload(); } catch (e) { setError(e); }
  };
  return (
    <>
      <PageHead title="System configuration" subtitle="Business-rule parameters. Changes apply immediately, no redeploy needed." />
      <ErrorBox error={error} /><Notice>{saved}</Notice>
      <section className="card" aria-label="Settings">
        {!list ? <Loading /> : (
          <DataTable label="Business-rule settings">
            <thead><tr><th>Setting</th><th>Description</th><th>Value</th><th><span className="sr-only">Actions</span></th></tr></thead>
            <tbody>{list.map((s) => {
              const value = draft[s.key] ?? s.value;
              const dirty = draft[s.key] !== undefined && draft[s.key] !== s.value;
              const inputId = `set-${s.key}`;
              return (
                <tr key={s.key}><td><label htmlFor={inputId} style={{ margin: 0 }}><code>{s.key}</code></label></td><td className="small">{s.description}</td>
                  <td style={{ minWidth: 140 }}>{s.valueType === "BOOLEAN"
                    ? <select id={inputId} value={value} onChange={(e) => setDraft({ ...draft, [s.key]: e.target.value })}><option value="true">Yes</option><option value="false">No</option></select>
                    : <input id={inputId} inputMode={s.valueType === "TEXT" ? "text" : "decimal"} value={value} onChange={(e) => setDraft({ ...draft, [s.key]: e.target.value })} />}</td>
                  <td>{dirty && <button className="primary small" onClick={() => save(s.key)}>Save<span className="sr-only"> {s.key}</span></button>}</td></tr>);
            })}</tbody>
          </DataTable>)}
      </section>
    </>
  );
}
