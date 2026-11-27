"use client";

import { DesktopNav } from "./DesktopNav";
import { FloatingDock } from "./FloatingDock";
import { UnitsProvider } from "@/providers/UnitsProvider";
import { ProtectedRoute } from "@/components/auth/ProtectedRoute";
import { NavigationTracker } from "@/components/ui/BackButton";
import { ToastProvider } from "@/components/ui/ToastProvider";

export function AppShell({ children }: { children: React.ReactNode }) {
  return <ProtectedRoute><UnitsProvider><ToastProvider><div className="shell">
    <NavigationTracker />
    <a className="skip-link button" href="#main">Skip to content</a>
    <DesktopNav /><main id="main">{children}</main><FloatingDock />
  </div></ToastProvider></UnitsProvider></ProtectedRoute>;
}
