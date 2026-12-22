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
import AccountSettings from "./pages/AccountSettings";
import Notifications from "./pages/Notifications";
import AdminStudents from "./pages/admin/Students";
import AdminCatalog from "./pages/admin/Catalog";
import Reports from "./pages/admin/Reports";
import Settings from "./pages/admin/Settings";
import Degree from "./pages/Degree";
import Records from "./pages/Records";
import ScheduleBuilder from "./pages/ScheduleBuilder";
import Evaluations from "./pages/Evaluations";
import Advising, { AdviseeDetail } from "./pages/Advising";
import Approvals from "./pages/Approvals";
import Finance from "./pages/admin/Finance";
import Terms from "./pages/admin/Terms";
import Audit from "./pages/admin/Audit";
import { ForgotPassword, ResetPassword, SsoLanding, Verify } from "./pages/Public";

export default function App() {
  const { user, loading } = useAuth();
  if (loading) return null;
  // Pages anyone can open, signed in or not.
  const publicRoutes = [
    <Route key="v" path="/verify" element={<Verify />} />,
    <Route key="vc" path="/verify/:code" element={<Verify />} />,
  ];
  if (!user) {
    return (
      <Routes>
        {publicRoutes}
        <Route path="/register" element={<Register />} />
        <Route path="/forgot-password" element={<ForgotPassword />} />
        <Route path="/reset-password" element={<ResetPassword />} />
        <Route path="/sso" element={<SsoLanding />} />
        <Route path="*" element={<Login />} />
      </Routes>
    );
  }
  const admin = user.role === "ADMIN";
  const student = user.role === "STUDENT";
  const staff = user.role === "PROFESSOR" || admin;
  const advises = user.role === "ADVISOR" || admin;
  return (
    <Routes>
      {publicRoutes}
      <Route path="/sso" element={<Navigate to="/" replace />} />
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
        <Route path="account" element={<AccountSettings />} />
        <Route path="notifications" element={<Notifications />} />
        {student && <Route path="degree" element={<Degree />} />}
        {student && <Route path="records" element={<Records />} />}
        {student && <Route path="schedule-builder" element={<ScheduleBuilder />} />}
        {student && <Route path="evaluations" element={<Evaluations />} />}
        {advises && <Route path="advising" element={<Advising />} />}
        {advises && <Route path="advising/:id" element={<AdviseeDetail />} />}
        {staff && <Route path="approvals" element={<Approvals />} />}
        {admin && <Route path="admin/finance" element={<Finance />} />}
        {admin && <Route path="admin/terms" element={<Terms />} />}
        {admin && <Route path="admin/audit" element={<Audit />} />}
        {admin && <Route path="admin/students" element={<AdminStudents />} />}
        {admin && <Route path="admin/catalog" element={<AdminCatalog />} />}
        {admin && <Route path="admin/reports" element={<Reports />} />}
        {admin && <Route path="admin/settings" element={<Settings />} />}
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  );
}
