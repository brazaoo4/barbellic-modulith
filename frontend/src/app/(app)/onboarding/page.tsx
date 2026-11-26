"use client";

import Link from "next/link";
import { ArrowRight, Dumbbell } from "lucide-react";
import { HevyConnectForm } from "@/components/connections/HevyConnectForm";
import { NotificationCards } from "@/components/connections/NotificationCards";
import { ErrorCard, LoadingCard } from "@/components/ui/EmptyState";
import { GlassCard } from "@/components/ui/GlassCard";
import { getHevyStatus } from "@/lib/api/connections";
import { useResource } from "@/lib/useResource";

export default function OnboardingPage() {
  const status = useResource(getHevyStatus);
  const connected = status.data?.status === "CONNECTED";
  return <div className="stack narrow-page"><header className="page-head"><span className="eyebrow">Getting started · Step {connected ? "2 of 2" : "1 of 2"}</span>
    <h1>{connected ? "Choose your notifications" : "Bring your workouts into Barbellic"}</h1></header>
    {status.error ? <ErrorCard error={status.error} retry={status.reload} /> : !status.data ? <LoadingCard /> : connected ? <>
      <p className="muted">Hevy is connected. Link a channel for workout reviews, or come back to this in Settings.</p><NotificationCards />
    </> : <GlassCard className="stack"><Dumbbell className="text-teal" /><h2>Connect Hevy</h2>
      <p className="muted">Sign in with your Hevy account or use a PRO API key. Your first sync starts when you connect.</p>
      <HevyConnectForm onConnected={status.reload} /></GlassCard>}
    <Link className="button justify-self-start" href="/">Skip to Dashboard <ArrowRight size={16} /></Link>
  </div>;
}
