"use client";

import { useEffect, useId, useRef } from "react";
import { X } from "lucide-react";

export function ModalDialog({
  open,
  onClose,
  title,
  className,
  headerActions,
  children,
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  className?: string;
  headerActions?: React.ReactNode;
  children: React.ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  useEffect(() => {
    const dialog = ref.current;
    if (open && dialog && !dialog.open) dialog.showModal();
    else if (!open && dialog?.open) dialog.close();
  }, [open]);
  return <dialog ref={ref} className={className} aria-labelledby={id} closedby="any" onClose={onClose} onClick={(event) => {
    if (event.target !== ref.current) return;
    const box = event.currentTarget.getBoundingClientRect();
    if (event.clientX < box.left || event.clientX > box.right || event.clientY < box.top || event.clientY > box.bottom) onClose();
  }}>
    <div className="spread mb-4">
      <h2 id={id}>{title}</h2>
      <div className="row">
        {headerActions}
        <button type="button" aria-label="Close dialog" className="icon-button" onClick={onClose}><X size={18} /></button>
      </div>
    </div>
    {open ? children : null}
  </dialog>;
}
