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
    <div className="settings-grid"><GlassCard className="settings-card">
      <div className="spread"><h2>Account &amp; units</h2><span className="chip">{user?.role === "ROLE_ADMIN" ? "Admin" : "Athlete"}</span></div>
      <div>{user?.displayName && <h3>{user.displayName}</h3>}<p className="muted break-all">{user?.email}</p></div>
      <div className="settings-inline-row">
        <div className="min-w-0"><h3>Weight units</h3><p className="small muted">Used on this device for weights and volume.</p></div>
        <SegmentedControl compact label="Weight units" value={unit} onChange={setUnit} options={[{ label: "kg", value: "kg" }, { label: "lb", value: "lb" }]} />
      </div>
      {error && <p role="alert" className="notice">{error}</p>}
      <div className="settings-card-footer spread">
        <button className="button" disabled={busy} onClick={() => run(logout)}><LogOut size={16} />Log out</button>
        <div className="row-wrap">
          <Link className="text-link small" href="/body">Body measurements</Link>
          {user?.role === "ROLE_ADMIN" && <Link className="row text-link small" href="/settings/admin">Admin AI settings <ArrowUpRight size={15} /></Link>}
        </div>
      </div>
    </GlassCard><HevySettings /><NotificationCards /><DataResetCard /></div>
  </div>;
}
