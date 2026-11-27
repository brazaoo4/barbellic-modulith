"use client";

import Link from "next/link";
import { NavLinks } from "./FloatingDock";

export function DesktopNav() {
  return (
    <header className="desktop-nav glass-panel">
      <Link href="/" className="wordmark">Barbellic</Link>
      <nav aria-label="Main navigation" className="row"><NavLinks includeBody /></nav>
    </header>
  );
}
