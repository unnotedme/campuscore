import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from "react";
import { api, type Lang, type User } from "./api";
import { useAuth } from "./auth";

/**
 * I18N-01: English and Spanish. Strings are keyed by their English text, so an untranslated string
 * simply shows in English. The choice is saved on the account (PUT /auth/me/language) and in this
 * browser, and <html lang> follows it (WCAG 3.1.1).
 */
const ES: Record<string, string> = {
  // navigation
  "Dashboard": "Inicio", "Enrollment": "Matrícula", "My classes": "Mis clases", "Teaching": "Docencia", "Grades": "Calificaciones",
  "Degree progress": "Progreso de la carrera", "Schedule builder": "Generador de horarios", "Account & records": "Cuenta y expediente",
  "Evaluations": "Evaluaciones", "Calendar": "Calendario", "Messages": "Mensajes", "Notifications": "Notificaciones",
  "AI assistant": "Asistente IA", "Advising": "Tutoría", "My advisees": "Mis tutorados", "Approvals": "Aprobaciones",
  "Registrar": "Secretaría", "Students": "Estudiantes", "Catalogue & sections": "Catálogo y grupos", "Reports": "Informes",
  "Finance": "Finanzas", "Terms & rollover": "Periodos y traspaso", "Audit log": "Registro de auditoría", "Settings": "Configuración",
  "My profile": "Mi perfil", "Your account": "Tu cuenta", "Sign out": "Cerrar sesión", "Language": "Idioma", "Skip to main content": "Saltar al contenido principal",
  "Show navigation menu": "Mostrar menú de navegación", "Hide navigation menu": "Ocultar menú de navegación",
  "Close navigation menu": "Cerrar menú de navegación", "Main": "Principal", "Navigation menu": "Menú de navegación",
  "Student": "Estudiante", "Professor": "Profesor", "Advisor": "Tutor",
  // sign-in pages
  "Sign in to the Student Information System": "Inicia sesión en el Sistema de Información Estudiantil",
  "E-mail": "Correo electrónico", "Password": "Contraseña", "Sign in": "Iniciar sesión", "Signing in…": "Iniciando sesión…",
  "Forgot your password?": "¿Olvidaste tu contraseña?", "New student?": "¿Nuevo estudiante?", "Apply here": "Solicita aquí",
  "Try a demo account": "Prueba una cuenta de demostración", "Verify a document": "Verificar un documento",
  "Reset your password": "Restablecer la contraseña", "Send reset link": "Enviar enlace", "New password": "Nueva contraseña",
  "Set new password": "Guardar nueva contraseña", "Back to sign in": "Volver a iniciar sesión",
  // common
  "Loading…": "Cargando…", "Save": "Guardar", "Cancel": "Cancelar", "Delete": "Eliminar", "Approve": "Aprobar", "Deny": "Denegar",
  "Return": "Devolver", "Submit": "Enviar", "Download": "Descargar", "Send": "Enviar", "Clear chat": "Borrar chat",
  "Mark all as read": "Marcar todo como leído", "Mark as read": "Marcar como leído", "Preferences": "Preferencias",
  "Ask the assistant…": "Pregunta al asistente…", "Thinking…": "Pensando…",
  "Your campus account is not linked to CampusCore yet. Ask the registrar.": "Tu cuenta del campus aún no está vinculada a CampusCore. Consulta con secretaría.",
  "Campus sign-in did not finish. Try again, or use your CampusCore password.": "No se completó el inicio de sesión del campus. Inténtalo de nuevo o usa tu contraseña de CampusCore.",
  // account settings
  "Account settings": "Configuración de la cuenta", "Profile picture": "Foto de perfil", "Upload a picture": "Subir una foto",
  "Change picture": "Cambiar foto", "Remove picture": "Quitar foto", "Your profile picture": "Tu foto de perfil",
  "No picture yet, showing your initials": "Aún no hay foto; se muestran tus iniciales",
  "PNG, JPEG or WebP, up to 2 MB. It is cropped to a square.": "PNG, JPEG o WebP, hasta 2 MB. Se recorta en forma cuadrada.",
  "Profile picture saved.": "Foto de perfil guardada.", "Profile picture removed.": "Foto de perfil eliminada.",
  "Language used in CampusCore": "Idioma de CampusCore", "Picture file": "Archivo de la foto",
  "Saved to your account, so it follows you to any device after you sign in.": "Se guarda en tu cuenta y te acompaña en cualquier dispositivo al iniciar sesión.",
  "Notification preferences": "Preferencias de notificaciones",
};

interface I18n { lang: Lang; t: (s: string) => string; setLang: (l: Lang) => Promise<void> }
const Ctx = createContext<I18n>({ lang: "en", t: (s) => s, setLang: async () => {} });
const KEY = "cc.lang";

export function I18nProvider({ children }: { children: ReactNode }) {
  const { user, updateUser } = useAuth();
  const [lang, setLocal] = useState<Lang>(() => (localStorage.getItem(KEY) as Lang) ?? (navigator.language.startsWith("es") ? "es" : "en"));
  useEffect(() => { if (user?.language && user.language !== lang) setLocal(user.language); }, [user?.language]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { document.documentElement.lang = lang; localStorage.setItem(KEY, lang); }, [lang]);
  const t = useCallback((s: string) => (lang === "es" ? ES[s] ?? s : s), [lang]);
  const setLang = useCallback(async (l: Lang) => {
    setLocal(l);
    if (user) updateUser(await api.put<User>("/auth/me/language", { language: l }));
  }, [user, updateUser]);
  return <Ctx.Provider value={{ lang, t, setLang }}>{children}</Ctx.Provider>;
}

export const useT = () => useContext(Ctx);
