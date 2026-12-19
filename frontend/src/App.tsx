import { Navigate, Route, Routes } from "react-router-dom";
import { useAuth } from "./auth";
import Layout from "./components/Layout";
import Login from "./pages/Login";
import Register from "./pages/Register";
import Dashboard from "./pages/Dashboard";
import EnrollmentPage from "./pages/Enrollment";
import Classes from "./pages/Classes";
import ClassDetail from "./pages/ClassDetail";
import Grades from "./pages/Grades";
import CalendarPage from "./pages/Calendar";
import Messages from "./pages/Messages";
import Assistant from "./pages/Assistant";
import Profile from "./pages/Profile";
import Notifications from "./pages/Notifications";
import AdminStudents from "./pages/admin/Students";
import AdminCatalog from "./pages/admin/Catalog";
import Reports from "./pages/admin/Reports";
import Settings from "./pages/admin/Settings";

export default function App() {
  const { user, loading } = useAuth();
  if (loading) return null;
  if (!user) {
    return (
      <Routes>
        <Route path="/register" element={<Register />} />
        <Route path="*" element={<Login />} />
      </Routes>
    );
  }
  const admin = user.role === "ADMIN";
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route index element={<Dashboard />} />
        <Route path="enrollment" element={<EnrollmentPage />} />
        <Route path="classes" element={<Classes />} />
        <Route path="classes/:id" element={<ClassDetail />} />
        <Route path="grades" element={<Grades />} />
        <Route path="calendar" element={<CalendarPage />} />
        <Route path="messages" element={<Messages />} />
        <Route path="messages/:id" element={<Messages />} />
        <Route path="assistant" element={<Assistant />} />
        <Route path="profile" element={<Profile />} />
        <Route path="notifications" element={<Notifications />} />
        {admin && <Route path="admin/students" element={<AdminStudents />} />}
        {admin && <Route path="admin/catalog" element={<AdminCatalog />} />}
        {admin && <Route path="admin/reports" element={<Reports />} />}
        {admin && <Route path="admin/settings" element={<Settings />} />}
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  );
}
