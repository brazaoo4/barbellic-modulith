"use client";

import { Fragment, useEffect } from "react";
import { useRouter } from "next/navigation";
import { useAuth } from "@/providers/AuthProvider";

export function ProtectedRoute({ children }: { children: React.ReactNode }) {
  const { user, loading, error, refreshUser } = useAuth();
  const router = useRouter();
  useEffect(() => { if (!loading && !user && !error) router.replace("/login"); }, [loading, user, error, router]);
  if (error) return <main className="center-page"><section className="glass-panel auth-sheet stack">
    <h1>Connection interrupted</h1><p>{error}</p><button className="button" onClick={refreshUser}>Try again</button>
  </section></main>;
  if (loading || !user) return <main className="center-page"><p className="muted" role="status">Opening your training journal…</p></main>;
  return <Fragment key={user.userId}>{children}</Fragment>;
}
