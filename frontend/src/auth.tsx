import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from "react";
import { api, tokenStore, type User } from "./api";

interface AuthState {
  user: User | null;
  loading: boolean;
  login: (email: string, password: string) => Promise<void>;
  register: (data: Record<string, unknown>) => Promise<void>;
  logout: () => void;
  /** SSO-01: sign in with a token handed back by the single-sign-on redirect. */
  acceptToken: (token: string) => Promise<void>;
  updateUser: (u: User) => void;
}

const AuthContext = createContext<AuthState>(null!);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    if (!tokenStore.get()) { setLoading(false); return; }
    api.get<User>("/auth/me").then(setUser).catch(() => tokenStore.clear()).finally(() => setLoading(false));
  }, []);

  const accept = (r: { token: string; user: User }) => { tokenStore.set(r.token); setUser(r.user); };
  const login = useCallback(async (email: string, password: string) =>
    accept(await api.post("/auth/login", { email, password })), []);
  const register = useCallback(async (data: Record<string, unknown>) =>
    accept(await api.post("/auth/register", data)), []);
  const logout = useCallback(() => { tokenStore.clear(); setUser(null); }, []);
  const acceptToken = useCallback(async (token: string) => {
    tokenStore.set(token);
    try { setUser(await api.get<User>("/auth/me")); } catch (e) { tokenStore.clear(); throw e; }
  }, []);

  return <AuthContext.Provider value={{ user, loading, login, register, logout, acceptToken, updateUser: setUser }}>{children}</AuthContext.Provider>;
}

export const useAuth = () => useContext(AuthContext);
