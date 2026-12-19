import { useEffect, useState } from "react";
import { NavLink, Outlet, useLocation } from "react-router-dom";
import { api } from "../api";
import { useAuth } from "../auth";

export default function Layout() {
  const { user, logout } = useAuth();
  const location = useLocation();
  const [unread, setUnread] = useState({ notes: 0, msgs: 0 });

  // Light polling keeps badges fresh without websockets.
  useEffect(() => {
    const tick = () => Promise.all([
      api.get<{ count: number }>("/notifications/unread-count"),
      api.get<{ count: number }>("/conversations/unread-count"),
    ]).then(([n, m]) => setUnread({ notes: n.count, msgs: m.count })).catch(() => {});
    tick();
    const t = setInterval(tick, 20_000);
    return () => clearInterval(t);
  }, [location.pathname]);

  if (!user) return null;
  const count = (n: number) => (n > 0 ? <span className="badge warn">{n}</span> : null);
  const link = (to: string, label: string, extra?: React.ReactNode) =>
    <NavLink to={to} end={to === "/"}>{label}{extra}</NavLink>;

  return (
    <div className="shell">
      <nav className="nav">
        <div className="logo">Campus<span>Core</span></div>
        {link("/", "Dashboard")}
        {user.role === "STUDENT" && link("/enrollment", "Enrollment")}
        {user.role !== "ADMIN" && link("/classes", user.role === "PROFESSOR" ? "Teaching" : "My classes")}
        {user.role === "STUDENT" && link("/grades", "Grades")}
        {link("/calendar", "Calendar")}
        {link("/messages", "Messages", count(unread.msgs))}
        {link("/notifications", "Notifications", count(unread.notes))}
        {user.role !== "ADMIN" && link("/assistant", "AI assistant")}
        {user.role === "ADMIN" && <>
          <div className="group">Registrar</div>
          {link("/admin/students", "Students")}
          {link("/admin/catalog", "Catalogue & sections")}
          {link("/admin/reports", "Reports")}
          {link("/admin/settings", "Settings")}
          {link("/assistant", "AI assistant")}
        </>}
        <div className="spacer" />
        <div className="me">
          <div style={{ color: "#fff" }}>{user.fullName}</div>
          <div className="small">{user.role.toLowerCase()}{user.role === "STUDENT" && <> · <NavLink to="/profile">profile</NavLink></>}</div>
          <button onClick={logout}>Sign out</button>
        </div>
      </nav>
      <main className="main"><Outlet /></main>
    </div>
  );
}
