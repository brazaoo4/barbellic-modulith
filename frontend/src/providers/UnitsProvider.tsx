"use client";

import { createContext, useContext, useEffect, useState } from "react";
import type { Unit } from "@/lib/units";

const key = "barbellic:unit";
const Context = createContext<{ unit: Unit; setUnit: (value: Unit) => void } | null>(null);

export function UnitsProvider({ children }: { children: React.ReactNode }) {
  const [unit, update] = useState<Unit>("kg");
  useEffect(() => {
    const read = () => {
      try { update(localStorage.getItem(key) === "lb" ? "lb" : "kg"); } catch { /* In-memory preference remains available. */ }
    };
    read();
    window.addEventListener("storage", read);
    return () => window.removeEventListener("storage", read);
  }, []);
  function setUnit(value: Unit) {
    update(value);
    try { localStorage.setItem(key, value); } catch { /* Storage may be disabled. */ }
  }
  return <Context.Provider value={{ unit, setUnit }}>{children}</Context.Provider>;
}
export function useUnits() {
  const value = useContext(Context);
  if (!value) throw new Error("UnitsProvider is missing");
  return value;
}
