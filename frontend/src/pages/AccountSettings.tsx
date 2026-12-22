import { useRef, useState, type ChangeEvent } from "react";
import { Link } from "react-router-dom";
import { api, type Lang, type User } from "../api";
import { useAuth } from "../auth";
import { useT } from "../i18n";
import { Avatar } from "../components/Avatar";
import { ErrorBox, Notice, PageHead } from "../components/ui";

const MAX_SIDE = 512;

/** Crops the middle square of the picture and scales it to at most 512×512 JPEG, so uploads stay small. */
async function prepare(file: File): Promise<Blob> {
  try {
    const bitmap = await createImageBitmap(file);
    const side = Math.min(bitmap.width, bitmap.height);
    const out = Math.min(side, MAX_SIDE);
    const canvas = document.createElement("canvas");
    canvas.width = canvas.height = out;
    const ctx = canvas.getContext("2d");
    if (!ctx) return file;
    ctx.fillStyle = "#fff";
    ctx.fillRect(0, 0, out, out);
    ctx.drawImage(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side, 0, 0, out, out);
    const blob = await new Promise<Blob | null>((r) => canvas.toBlob(r, "image/jpeg", 0.88));
    return blob ?? file;
  } catch {
    return file;   // the server checks the type and size and explains what is wrong
  }
}

export default function AccountSettings() {
  const { user, updateUser } = useAuth();
  const { t, lang, setLang } = useT();
  const fileInput = useRef<HTMLInputElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [saved, setSaved] = useState<string | null>(null);
  if (!user) return null;

  const run = async (work: () => Promise<void>, done: string) => {
    setBusy(true); setError(null); setSaved(null);
    try { await work(); setSaved(done); } catch (err) { setError(err); } finally { setBusy(false); }
  };

  const choose = (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    run(async () => {
      const form = new FormData();
      form.append("file", await prepare(file), "avatar.jpg");
      updateUser(await api.put<User>("/auth/me/avatar", form));
    }, t("Profile picture saved."));
  };

  const remove = () => run(async () => updateUser(await api.del<User>("/auth/me/avatar")), t("Profile picture removed."));

  const changeLang = (l: Lang) => run(() => setLang(l), l === "es" ? "Idioma guardado." : "Language saved.");

  return (
    <>
      <PageHead title={t("Account settings")} subtitle={<>{user.fullName} · {user.email}</>} />
      <ErrorBox error={error} />
      <Notice>{saved}</Notice>
      <div className="grid g2">
        <section className="card" aria-labelledby="pic-title">
          <h2 id="pic-title">{t("Profile picture")}</h2>
          <div className="avatar-editor">
            <Avatar userId={user.id} name={user.fullName} version={user.avatarUpdatedAt} size={96}
              alt={user.avatarUpdatedAt ? t("Your profile picture") : t("No picture yet, showing your initials")} />
            <div className="stack">
              <p className="small muted" style={{ margin: 0 }}>{t("PNG, JPEG or WebP, up to 2 MB. It is cropped to a square.")}</p>
              <div className="row">
                <input ref={fileInput} id="avatar-file" type="file" accept="image/png,image/jpeg,image/webp" className="sr-only" tabIndex={-1} aria-label={t("Picture file")}
                  onChange={choose} disabled={busy} />
                <button type="button" className="primary" onClick={() => fileInput.current?.click()} disabled={busy}>
                  {user.avatarUpdatedAt ? t("Change picture") : t("Upload a picture")}
                </button>
                {user.avatarUpdatedAt && <button type="button" onClick={remove} disabled={busy}>{t("Remove picture")}</button>}
              </div>
            </div>
          </div>
        </section>
        <section className="card" aria-labelledby="lang-title">
          <h2 id="lang-title">{t("Language")}</h2>
          <label>{t("Language used in CampusCore")}
            <select className="w-auto" style={{ display: "block", marginTop: 6 }} value={lang} onChange={(e) => changeLang(e.target.value as Lang)} disabled={busy}>
              <option value="en" lang="en">English</option>
              <option value="es" lang="es">Español</option>
            </select>
          </label>
          <p className="small muted">{t("Saved to your account, so it follows you to any device after you sign in.")}</p>
          <p className="small"><Link to="/notifications">{t("Notification preferences")}</Link></p>
        </section>
      </div>
    </>
  );
}
