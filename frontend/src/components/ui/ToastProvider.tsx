"use client";

import { createContext, useCallback, useContext, useEffect, useState } from "react";
import { X } from "lucide-react";

const Context = createContext<(message: string) => void>(() => {});
export function ToastProvider({ children }: { children: React.ReactNode }) {
  const [toast, setToast] = useState<{ message: string } | null>(null);
  const show = useCallback((message: string) => setToast({ message }), []);
  useEffect(() => {
    if (!toast) return;
    const timer = setTimeout(() => setToast(null), 5500);
    return () => clearTimeout(timer);
  }, [toast]);
  return <Context.Provider value={show}>{children}<div role="status" aria-live="polite" className="toast-area">
    {toast && <div className="toast"><span>{toast.message}</span><button aria-label="Dismiss message" onClick={() => setToast(null)}><X size={18} /></button></div>}
  </div></Context.Provider>;
}
export const useToast = () => useContext(Context);
