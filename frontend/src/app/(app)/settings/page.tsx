"use client";

import Link from "next/link";
import { ArrowUpRight, LogOut } from "lucide-react";
import { HevySettings } from "@/components/connections/HevySettings";
import { NotificationCards } from "@/components/connections/NotificationCards";
import { DataResetCard } from "@/components/settings/DataResetCard";
import { GlassCard } from "@/components/ui/GlassCard";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { useAction } from "@/lib/useAction";
import { useAuth } from "@/providers/AuthProvider";
import { useUnits } from "@/providers/UnitsProvider";

export default function SettingsPage() {
  const { user, logout } = useAuth();
  const { unit, setUnit } = useUnits();
  const { run, busy, error } = useAction();
  return <div className="stack"><header className="page-head"><span className="eyebrow">Your preferences</span><h1>Settings</h1></header>
    <div className="settings-grid"><GlassCard className="stack">
      <div className="spread"><h2>Account &amp; units</h2><span className="chip">{user?.role === "ROLE_ADMIN" ? "Admin" : "Athlete"}</span></div>
      <div>{user?.displayName && <h3>{user.displayName}</h3>}<p className="muted break-all">{user?.email}</p></div>
      <div className="list-row stack gap-2"><h3>Weight units</h3><p className="small muted">Used for weights and lifted volume on this device.</p>
        <SegmentedControl label="Weight units" value={unit} onChange={setUnit} options={[{ label: "kg", value: "kg" }, { label: "lb", value: "lb" }]} /></div>
      <Link className="text-link small" href="/body">Body measurements</Link>
      {user?.role === "ROLE_ADMIN" && <Link className="row text-link" href="/settings/admin">Admin AI settings <ArrowUpRight size={16} /></Link>}
      {error && <p role="alert" className="notice">{error}</p>}
      <button className="button justify-self-start" disabled={busy} onClick={() => run(logout)}><LogOut size={16} />Log out</button>
    </GlassCard><HevySettings /><NotificationCards /><DataResetCard /></div>
  </div>;
}
