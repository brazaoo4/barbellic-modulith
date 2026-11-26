"use client";

import Link from "next/link";
import { NavLinks } from "./FloatingDock";
import { useUnits } from "@/providers/UnitsProvider";

export function DesktopNav() {
  const { unit, setUnit } = useUnits();
  return (
    <header className="desktop-nav glass-panel">
      <Link href="/" className="wordmark">Barbellic</Link>
      <nav aria-label="Main navigation" className="row"><NavLinks includeBody /></nav>
      <div className="unit-switch" role="group" aria-label="Weight unit">
        {(["kg", "lb"] as const).map((option) => (
          <button
            key={option}
            type="button"
            aria-pressed={unit === option}
            className={unit === option ? "active" : undefined}
            onClick={() => setUnit(option)}
          >
            {option}
          </button>
        ))}
      </div>
    </header>
  );
}
