"use client";

import { useState } from "react";
import { linkHevy } from "@/lib/api/connections";
import { useAction } from "@/lib/useAction";
import { SecretField } from "@/components/auth/SecretField";
import { SegmentedControl } from "@/components/ui/SegmentedControl";

export function HevyConnectForm({ onConnected }: { onConnected: () => void }) {
  const [method, setMethod] = useState<"OAUTH_CREDENTIALS" | "PRO_API_KEY">("OAUTH_CREDENTIALS");
  const { run, busy, error } = useAction();
  function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    void run(async () => {
      await linkHevy(method === "PRO_API_KEY" ? { authType: method, apiKey: String(data.get("apiKey")).trim() } :
        { authType: method, email: String(data.get("email")).trim(), password: String(data.get("password")) });
      form.reset();
      onConnected();
    });
  }
  return <form className="stack" onSubmit={submit}>
    <SegmentedControl label="How to connect Hevy" value={method} onChange={setMethod} disabled={busy}
      options={[{ value: "OAUTH_CREDENTIALS", label: "Hevy Account" }, { value: "PRO_API_KEY", label: "Hevy PRO Key" }]} />
    {method === "OAUTH_CREDENTIALS" ? <>
      <div className="field"><label htmlFor="hevy-email">Hevy email</label><input id="hevy-email" name="email" type="email" autoComplete="off" autoCapitalize="none" spellCheck={false} required /></div>
      <SecretField key="password" label="Hevy password" name="password" />
    </> : <SecretField key="key" label="Hevy PRO API key" name="apiKey" />}
    {error && <p role="alert" className="notice">{error}</p>}
    <button className="button primary justify-self-start" disabled={busy}>{busy ? "Connecting…" : "Connect Hevy"}</button>
  </form>;
}
