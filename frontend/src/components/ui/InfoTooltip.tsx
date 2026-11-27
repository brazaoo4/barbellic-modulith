"use client";

import { Info } from "lucide-react";
import { useEffect, useId, useRef, useState } from "react";

export function InfoTooltip({
  label,
  align = "right",
  children,
}: {
  label: string;
  align?: "right" | "left";
  children: React.ReactNode;
}) {
  const [open, setOpen] = useState(false);
  const id = useId();
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    function onPointerDown(event: PointerEvent) {
      if (!ref.current?.contains(event.target as Node)) setOpen(false);
    }
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") setOpen(false);
    }
    document.addEventListener("pointerdown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("pointerdown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open]);

  return (
    <div ref={ref} className={`info-tip${align === "left" ? " align-left" : ""}`}>
      <button type="button" aria-label={label} aria-expanded={open} aria-controls={id} onClick={() => setOpen(!open)}>
        <Info size={16} />
      </button>
      {open && <p id={id} className="small">{children}</p>}
    </div>
  );
}
