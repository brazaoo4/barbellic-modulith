"use client";

import { useEffect, useState } from "react";
import { ExternalLink, MessageCircle, Send } from "lucide-react";
import { connectDiscord, disconnectChannel, initiateTelegram, listNotifications } from "@/lib/api/connections";
import { ApiError, errorMessage } from "@/lib/api/problem";
import { useAction } from "@/lib/useAction";
import { useResource } from "@/lib/useResource";
import { SecretField } from "@/components/auth/SecretField";
import { ErrorCard, LoadingCard } from "@/components/ui/EmptyState";
import { GlassCard } from "@/components/ui/GlassCard";

function TelegramCard({ connected, onChange }: { connected: boolean; onChange: () => void }) {
  const { run, busy, error, setError } = useAction();
  const [link, setLink] = useState<{ url: string; expires: number } | null>(null);
  const [remaining, setRemaining] = useState(0);
  useEffect(() => {
    if (!link || connected) return;
    let active = true;
    let poll: ReturnType<typeof setTimeout>;
    const clock = setInterval(() => {
      const seconds = Math.max(0, Math.ceil((link.expires - Date.now()) / 1000));
      setRemaining(seconds);
      if (!seconds) { setLink(null); setError("That link expired. Connect again for a new one."); }
    }, 1000);
    async function check() {
      try {
        const statuses = await listNotifications();
        if (!active) return;
        if (statuses.some((row) => row.channel === "TELEGRAM" && row.connected)) { setLink(null); onChange(); return; }
      } catch (cause) { if (active) setError(errorMessage(cause)); }
      if (active && Date.now() < link!.expires) poll = setTimeout(check, 3000);
    }
    poll = setTimeout(check, 3000);
    return () => { active = false; clearInterval(clock); clearTimeout(poll); };
  }, [link, connected, onChange, setError]);
  async function start() {
    const result = await initiateTelegram();
    const url = new URL(result.linkUrl);
    if (url.origin !== "https://t.me") { setError("Your server returned an invalid Telegram link."); return; }
    setRemaining(result.expiresInSeconds);
    setLink({ url: url.href, expires: Date.now() + result.expiresInSeconds * 1000 });
  }
  return <GlassCard className="settings-card"><div className="spread"><h2 className="row"><Send size={20} />Telegram</h2>
    <span className={`chip ${connected ? "text-emerald" : "text-muted"}`}>{connected ? "Connected" : "Not connected"}</span></div>
    <p className="muted">Receive workout reviews and reply with a recovery note.</p>
    <div className="settings-card-footer stack">
      {connected ? <button className="button justify-self-start" disabled={busy} onClick={() => run(async () => { await disconnectChannel("telegram"); onChange(); })}>Disconnect Telegram</button> :
        link ? <div className="stack"><a className="button primary justify-self-start" href={link.url} target="_blank" rel="noreferrer">Open in Telegram <ExternalLink size={15} /></a>
          <p className="small muted">Waiting for you to start the bot · {Math.floor(remaining / 60)}:{String(remaining % 60).padStart(2, "0")} left</p></div> :
        <button className="button justify-self-start" disabled={busy} onClick={() => run(start, (cause) => setError(cause instanceof ApiError && cause.status === 503
          ? "Telegram notifications are disabled on this server." : errorMessage(cause)))}>Connect Telegram</button>}
      {error && <p className="notice" role="status">{error}</p>}
    </div>
  </GlassCard>;
}

function DiscordCard({ connected, onChange }: { connected: boolean; onChange: () => void }) {
  const { run, busy, error, setError } = useAction();
  function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const value = String(new FormData(form).get("webhookUrl")).trim();
    if (!/^https:\/\/discord\.com\/api\/webhooks\/[^/?#\s]+\/[^/?#\s]+$/.test(value)) {
      setError("Enter a Discord webhook URL beginning with https://discord.com/api/webhooks/."); return;
    }
    void run(async () => { await connectDiscord(value); form.reset(); onChange(); });
  }
  return <GlassCard className="settings-card"><div className="spread"><h2 className="row"><MessageCircle size={20} />Discord</h2>
    <span className={`chip ${connected ? "text-emerald" : "text-muted"}`}>{connected ? "Connected" : "Not connected"}</span></div>
    {connected ? <><p className="muted">Webhook URL encrypted &amp; write-only.</p>
      <div className="settings-card-footer"><button className="button" disabled={busy} onClick={() => run(async () => { await disconnectChannel("discord"); onChange(); })}>Remove webhook</button></div></> :
      <form className="settings-card flex-1" onSubmit={submit}><p className="muted">Send workout reviews to your Discord channel.</p>
        <SecretField label="Discord webhook URL" name="webhookUrl" placeholder="https://discord.com/api/webhooks/…" />
        <div className="settings-card-footer"><button className="button" disabled={busy}>Connect Discord</button></div></form>}
    {error && <p role="alert" className="notice">{error}</p>}
  </GlassCard>;
}
export function NotificationCards() {
  const { data, error, reload } = useResource(listNotifications);
  if (error) return <ErrorCard error={error} retry={reload} />;
  if (!data) return <LoadingCard label="Loading notifications" />;
  return <><TelegramCard connected={data.some((item) => item.channel === "TELEGRAM" && item.connected)} onChange={reload} />
    <DiscordCard connected={data.some((item) => item.channel === "DISCORD" && item.connected)} onChange={reload} /></>;
}
