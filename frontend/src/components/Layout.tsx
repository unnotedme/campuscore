import { useCallback, useEffect, useRef, useState, type MouseEvent } from "react";
import { Link, NavLink, Outlet, useLocation } from "react-router-dom";
import { api, type Lang, type Role } from "../api";
import { useAuth } from "../auth";
import { useT } from "../i18n";
import { useLive, useLiveSocket, type LiveMessage } from "../live";
import Icon from "./Icon";

interface Item { to: string; label: string; icon: string; roles?: Role[]; badge?: "msgs" | "notes" }
interface Group { title?: string; items: Item[] }

const NAV: Group[] = [
  { items: [
    { to: "/", label: "Dashboard", icon: "dashboard" },
    { to: "/enrollment", label: "Enrollment", icon: "enroll", roles: ["STUDENT"] },
    { to: "/classes", label: "My classes", icon: "classes", roles: ["STUDENT"] },
    { to: "/classes", label: "Teaching", icon: "classes", roles: ["PROFESSOR"] },
    { to: "/grades", label: "Grades", icon: "grades", roles: ["STUDENT"] },
    { to: "/degree", label: "Degree progress", icon: "route", roles: ["STUDENT"] },
    { to: "/schedule-builder", label: "Schedule builder", icon: "puzzle", roles: ["STUDENT"] },
    { to: "/records", label: "Account & records", icon: "wallet", roles: ["STUDENT"] },
    { to: "/evaluations", label: "Evaluations", icon: "check", roles: ["STUDENT"] },
    { to: "/advising", label: "My advisees", icon: "compass", roles: ["ADVISOR"] },
    { to: "/approvals", label: "Approvals", icon: "check", roles: ["PROFESSOR", "ADMIN"] },
    { to: "/calendar", label: "Calendar", icon: "calendar" },
    { to: "/messages", label: "Messages", icon: "messages", badge: "msgs" },
    { to: "/notifications", label: "Notifications", icon: "bell", badge: "notes" },
    { to: "/assistant", label: "AI assistant", icon: "sparkle" },
  ] },
  { title: "Registrar", items: [
    { to: "/admin/students", label: "Students", icon: "users", roles: ["ADMIN"] },
    { to: "/admin/catalog", label: "Catalogue & sections", icon: "layers", roles: ["ADMIN"] },
    { to: "/advising", label: "Advising", icon: "compass", roles: ["ADMIN"] },
    { to: "/admin/finance", label: "Finance", icon: "wallet", roles: ["ADMIN"] },
    { to: "/admin/terms", label: "Terms & rollover", icon: "calendar", roles: ["ADMIN"] },
    { to: "/admin/reports", label: "Reports", icon: "chart", roles: ["ADMIN"] },
    { to: "/admin/audit", label: "Audit log", icon: "shield", roles: ["ADMIN"] },
    { to: "/admin/settings", label: "Settings", icon: "sliders", roles: ["ADMIN"] },
  ] },
];

const TITLES: [RegExp, string][] = [
  [/^\/$/, "Dashboard"], [/^\/enrollment/, "Enrollment"], [/^\/classes\/\d+/, "Class"], [/^\/classes/, "Classes"],
  [/^\/grades/, "Grades"], [/^\/calendar/, "Calendar"], [/^\/messages/, "Messages"], [/^\/notifications/, "Notifications"],
  [/^\/assistant/, "AI assistant"], [/^\/profile/, "Profile"], [/^\/admin\/students/, "Students"],
  [/^\/admin\/catalog/, "Catalogue & sections"], [/^\/admin\/reports/, "Reports"], [/^\/admin\/settings/, "Settings"],
  [/^\/degree/, "Degree progress"], [/^\/schedule-builder/, "Schedule builder"], [/^\/records/, "Account & records"],
  [/^\/evaluations/, "Evaluations"], [/^\/advising/, "Advising"], [/^\/approvals/, "Approvals"], [/^\/admin\/finance/, "Finance"],
  [/^\/admin\/terms/, "Terms & rollover"], [/^\/admin\/audit/, "Audit log"],
];

const DESKTOP = "(min-width: 1024px)";
function useMedia(query: string) {
  const [match, setMatch] = useState(() => window.matchMedia(query).matches);
  useEffect(() => {
    const m = window.matchMedia(query);
    const on = () => setMatch(m.matches);
    m.addEventListener("change", on);
    return () => m.removeEventListener("change", on);
  }, [query]);
  return match;
}

const ROLE_LABEL: Record<Role, string> = { ADMIN: "Registrar", PROFESSOR: "Professor", ADVISOR: "Advisor", STUDENT: "Student" };

const initials = (name: string) => name.replace(/^Dr\.\s*/, "").split(/\s+/).map((p) => p[0]).slice(0, 2).join("").toUpperCase();

export default function Layout() {
  const { user, logout } = useAuth();
  const { t, lang, setLang } = useT();
  const [toast, setToast] = useState<string | null>(null);
  const location = useLocation();
  const desktop = useMedia(DESKTOP);
  const [unread, setUnread] = useState({ notes: 0, msgs: 0 });
  // Desktop: the hamburger docks/undocks the sidebar (remembered). Phone/tablet: it opens a modal drawer.
  const [docked, setDocked] = useState(() => localStorage.getItem("cc.navDocked") !== "false");
  const [drawerOpen, setDrawerOpen] = useState(false);
  const open = desktop ? docked : drawerOpen;
  const overlay = !desktop && drawerOpen;

  const menuButton = useRef<HTMLButtonElement>(null);
  const drawer = useRef<HTMLDivElement>(null);
  const main = useRef<HTMLElement>(null);
  const firstRender = useRef(true);

  // LIVE-01: badges update when the server pushes an event; slow polling stays as a fallback.
  const refreshBadges = useCallback(() => {
    Promise.all([
      api.get<{ count: number }>("/notifications/unread-count"),
      api.get<{ count: number }>("/conversations/unread-count"),
    ]).then(([n, m]) => setUnread({ notes: n.count, msgs: m.count })).catch(() => {});
  }, []);
  useLiveSocket(!!user);
  useLive(useCallback((m: LiveMessage) => {
    refreshBadges();
    if (m.type === "notification" && typeof m.title === "string") setToast(m.title);
  }, [refreshBadges]));
  useEffect(() => {
    refreshBadges();
    const timer = setInterval(refreshBadges, 60_000);
    return () => clearInterval(timer);
  }, [location.pathname, refreshBadges]);
  useEffect(() => {
    if (!toast) return;
    const timer = setTimeout(() => setToast(null), 6000);
    return () => clearTimeout(timer);
  }, [toast]);

  const closeDrawer = useCallback((restoreFocus = true) => {
    setDrawerOpen(false);
    if (restoreFocus) requestAnimationFrame(() => menuButton.current?.focus());
  }, []);

  // On navigation: update the document title, close the drawer and move focus to the new page (WCAG 2.4.2, 2.4.3).
  useEffect(() => {
    const title = TITLES.find(([re]) => re.test(location.pathname))?.[1] ?? "CampusCore";
    document.title = `${t(title)} · CampusCore`;
    setDrawerOpen(false);
    if (firstRender.current) { firstRender.current = false; return; }
    requestAnimationFrame(() => {
      const h1 = main.current?.querySelector<HTMLElement>("h1");
      if (h1) { h1.tabIndex = -1; h1.focus(); } else main.current?.focus();
    });
  }, [location.pathname]); // eslint-disable-line react-hooks/exhaustive-deps

  // Modal drawer: focus the first link on open, close on Escape.
  useEffect(() => {
    if (!overlay) return;
    drawer.current?.querySelector<HTMLElement>("a, button")?.focus();
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") closeDrawer(); };
    document.addEventListener("keydown", onKey);
    document.body.classList.add("no-scroll");
    return () => { document.removeEventListener("keydown", onKey); document.body.classList.remove("no-scroll"); };
  }, [overlay, closeDrawer]);

  if (!user) return null;

  const toggle = () => {
    if (desktop) setDocked((d) => { localStorage.setItem("cc.navDocked", String(!d)); return !d; });
    else setDrawerOpen((o) => !o);
  };
  const skip = (e: MouseEvent) => {
    e.preventDefault();
    const h1 = main.current?.querySelector<HTMLElement>("h1");
    if (h1) { h1.tabIndex = -1; h1.focus(); } else main.current?.focus();
  };
  const count = (k?: "msgs" | "notes") => (k ? unread[k] : 0);
  const visible = (i: Item) => !i.roles || i.roles.includes(user.role);

  return (
    <div className={`app ${desktop && docked ? "docked" : ""}`}>
      <a className="skip-link" href="#main" onClick={skip}>{t("Skip to main content")}</a>

      <header className="topbar" inert={overlay}>
        <button ref={menuButton} type="button" className="icon-btn" onClick={toggle}
          aria-expanded={open} aria-controls="site-nav" aria-label={t(open ? "Hide navigation menu" : "Show navigation menu")}>
          <Icon name="menu" size={22} />
        </button>
        <Link to="/" className="brand" aria-label="CampusCore home">Campus<span>Core</span></Link>
        <div className="topbar-actions">
          <NavLink to="/messages" className="icon-btn with-badge"
            aria-label={`${t("Messages")}${unread.msgs ? `, ${unread.msgs} unread` : ""}`}>
            <Icon name="messages" />{unread.msgs > 0 && <span className="dot" aria-hidden="true">{unread.msgs}</span>}
          </NavLink>
          <NavLink to="/notifications" className="icon-btn with-badge"
            aria-label={`${t("Notifications")}${unread.notes ? `, ${unread.notes} unread` : ""}`}>
            <Icon name="bell" />{unread.notes > 0 && <span className="dot" aria-hidden="true">{unread.notes}</span>}
          </NavLink>
          {user.role === "STUDENT"
            ? <Link to="/profile" className="avatar"><span aria-hidden="true">{initials(user.fullName)}</span><span className="sr-only">Your profile</span></Link>
            : <span className="avatar" aria-hidden="true">{initials(user.fullName)}</span>}
        </div>
      </header>

      {overlay && <div className="backdrop" onClick={() => closeDrawer()} aria-hidden="true" />}

      <div ref={drawer} id="site-nav" className={`drawer ${open ? "open" : ""} ${desktop ? "is-docked" : "is-overlay"}`}
        {...(overlay ? { role: "dialog", "aria-modal": true, "aria-label": t("Navigation menu") } : {})}>
        {!desktop && (
          <div className="drawer-head">
            <span className="brand">Campus<span>Core</span></span>
            <button type="button" className="icon-btn" onClick={() => closeDrawer()} aria-label={t("Close navigation menu")}><Icon name="close" size={22} /></button>
          </div>)}
        <nav aria-label={t("Main")}>
          {NAV.map((g, gi) => {
            const items = g.items.filter(visible);
            if (!items.length) return null;
            const headingId = `nav-group-${gi}`;
            return (
              <div key={gi} className="nav-group">
                {g.title && <div className="nav-group-title" id={headingId}>{t(g.title)}</div>}
                <ul aria-labelledby={g.title ? headingId : undefined}>
                  {items.map((i) => (
                    <li key={i.to + i.label}>
                      <NavLink to={i.to} end={i.to === "/"} onClick={() => !desktop && setDrawerOpen(false)}>
                        <Icon name={i.icon} /><span className="nav-label">{t(i.label)}</span>
                        {count(i.badge) > 0 && <span className="badge warn">{count(i.badge)}<span className="sr-only"> unread</span></span>}
                      </NavLink>
                    </li>))}
                </ul>
              </div>);
          })}
        </nav>
        <section className="me-section" aria-label={t("Your account")}>
        <div className="me-card">
          <span className="avatar" aria-hidden="true">{initials(user.fullName)}</span>
          <div className="me-text">
            <div className="me-name">{user.fullName}</div>
            <div className="me-role">{t(ROLE_LABEL[user.role])}</div>
          </div>
        </div>
        <ul className="me-actions">
          {user.role === "STUDENT" && <li><NavLink to="/profile"><Icon name="user" /><span className="nav-label">{t("My profile")}</span></NavLink></li>}
          <li><button type="button" onClick={logout}><Icon name="logout" /><span className="nav-label">{t("Sign out")}</span></button></li>
        </ul>
        <label className="lang-switch">
          <Icon name="globe" /><span className="nav-label">{t("Language")}</span>
          <select value={lang} onChange={(e) => setLang(e.target.value as Lang)}>
            <option value="en" lang="en">English</option>
            <option value="es" lang="es">Español</option>
          </select>
        </label>
        </section>
      </div>

      <main id="main" ref={main} tabIndex={-1} inert={overlay}>
        <div className="main-inner"><Outlet /></div>
      </main>
      <div className="toast-region" role="status" aria-live="polite">
        {toast && <div className="toast"><Icon name="bell" size={18} /><span>{toast}</span>
          <button type="button" className="icon-btn" onClick={() => setToast(null)} aria-label="Dismiss"><Icon name="close" size={16} /></button></div>}
      </div>
    </div>
  );
}
