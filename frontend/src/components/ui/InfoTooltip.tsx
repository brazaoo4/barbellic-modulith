"use client";

import { Info } from "lucide-react";
import { useId, useState } from "react";

export function InfoTooltip({ label, children }: { label: string; children: React.ReactNode }) {
  const [open, setOpen] = useState(false);
  const id = useId();
  return <div className="info-tip" onKeyDown={(e) => { if (e.key === "Escape") setOpen(false); }}>
    <button type="button" aria-label={label} aria-expanded={open} aria-controls={id} onClick={() => setOpen(!open)}><Info size={16} /></button>
    {open && <p id={id} className="small">{children}</p>}
  </div>;
}
