"use client";

import { createContext, useCallback, useContext, useEffect, useRef, useState } from "react";
import * as auth from "@/lib/api/auth";
import { changeSession, sessionEnded } from "@/lib/api/client";
import { ApiError, errorMessage } from "@/lib/api/problem";
import type { AuthenticatedUser, AuthUserResponse } from "@/lib/api/types";

type User = AuthenticatedUser & { displayName?: string };
type Auth = {
  user: User | null; loading: boolean; error: string | null;
  login: (email: string, password: string) => Promise<void>;
  register: (email: string, name: string, password: string) => Promise<void>;
  logout: () => Promise<void>; refreshUser: () => Promise<void>;
};
const Context = createContext<Auth | null>(null);
const sessionKey = "barbellic:session-change";
function notifyTabs() {
  try { localStorage.setItem(sessionKey, crypto.randomUUID()); } catch { /* Storage is optional. */ }
}

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const revision = useRef(0);
  const refreshUser = useCallback(async () => {
    const ticket = ++revision.current;
    setLoading(true);
    setError(null);
    try {
      const me = await auth.getMe();
      if (ticket === revision.current) setUser((prior) => prior?.userId === me.userId ? { ...prior, ...me } : me);
    } catch (cause) {
      if (ticket !== revision.current) return;
      setUser(null);
      if (!(cause instanceof ApiError && cause.status === 401)) setError(errorMessage(cause));
    } finally { if (ticket === revision.current) setLoading(false); }
  }, []);
  useEffect(() => {
    const end = () => { revision.current++; setUser(null); setLoading(false); setError(null); };
    const changed = (event: StorageEvent) => {
      if (event.key === sessionKey) { changeSession(); void refreshUser(); }
    };
    let mounted = true;
    void Promise.resolve().then(() => { if (mounted) return refreshUser(); });
    window.addEventListener(sessionEnded, end);
    window.addEventListener("storage", changed);
    return () => {
      mounted = false;
      window.removeEventListener(sessionEnded, end);
      window.removeEventListener("storage", changed);
    };
  }, [refreshUser]);
  async function enter(result: AuthUserResponse) {
    changeSession();
    const ticket = ++revision.current;
    const me = await auth.getMe();
    if (ticket !== revision.current) return;
    setUser(me.userId === result.id ? { ...me, displayName: result.displayName } : me);
    setError(null);
    setLoading(false);
    notifyTabs();
  }
  const value: Auth = {
    user, loading, error, refreshUser,
    login: async (email, password) => enter(await auth.login(email, password)),
    register: async (email, name, password) => enter(await auth.register(email, name, password)),
    logout: async () => {
      await auth.logout();
      revision.current++;
      changeSession();
      setUser(null);
      notifyTabs();
    },
  };
  return <Context.Provider value={value}>{children}</Context.Provider>;
}
export function useAuth() {
  const value = useContext(Context);
  if (!value) throw new Error("AuthProvider is missing");
  return value;
}
