"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { ArrowRight, Dumbbell } from "lucide-react";
import { useAuth } from "@/providers/AuthProvider";
import { ApiError, errorMessage } from "@/lib/api/problem";
import { SecretField } from "./SecretField";

export function AuthForm({ registering = false }: { registering?: boolean }) {
  const auth = useAuth();
  const router = useRouter();
  const [error, setError] = useState("");
  const [disabled, setDisabled] = useState(false);
  const [busy, setBusy] = useState(false);
  useEffect(() => { if (auth.user) router.replace("/"); }, [auth.user, router]);
  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    setError(""); setBusy(true);
    try {
      const email = String(data.get("email")).trim();
      const password = String(data.get("password"));
      if (registering) await auth.register(email, String(data.get("displayName")).trim(), password);
      else await auth.login(email, password);
    } catch (cause) {
      if (cause instanceof ApiError && cause.isRegistrationDisabled()) setDisabled(true);
      else setError(errorMessage(cause));
    } finally { setBusy(false); }
  }
  return <div className="center-page"><section className="glass-panel auth-sheet stack">
    <div className="row mb-4"><Dumbbell aria-hidden className="text-teal" /><span className="wordmark">Barbellic</span></div>
    <div className="page-head"><span className="eyebrow">Your training journal</span>
      <h1>{registering ? "Create your account" : "Welcome back"}</h1></div>
    {disabled ? <p className="notice" role="status">Public registration is turned off by your server administrator.</p> :
      <form className="stack" onSubmit={submit}>
        {registering && <div className="field"><label htmlFor="name">Display name</label><input id="name" name="displayName" autoComplete="name" required /></div>}
        <div className="field"><label htmlFor="email">Email</label><input id="email" type="email" name="email" autoComplete="email"
          autoCorrect="off" autoCapitalize="none" spellCheck={false} required /></div>
        <SecretField label="Password" name="password" autoComplete={registering ? "new-password" : "current-password"} />
        <div aria-live="polite">{error && <p className="notice">{error}</p>}</div>
        <button className="button primary" disabled={busy || auth.loading}>{busy ? "One moment…" : registering ? "Create account" : "Log in"}<ArrowRight size={17} /></button>
      </form>}
    <p className="small muted">{registering ? "Already have an account? " : "New to Barbellic? "}
      <Link className="text-link" href={registering ? "/login" : "/register"}>{registering ? "Log in" : "Create an account"}</Link></p>
  </section></div>;
}
