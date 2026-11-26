"use client";

import { useRef, useState } from "react";
import { errorMessage } from "./api/problem";

export function useAction() {
  const running = useRef(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function run(action: () => Promise<void>, onError?: (cause: unknown) => void) {
    if (running.current) return;
    running.current = true; setBusy(true); setError("");
    try { await action(); }
    catch (cause) { if (onError) onError(cause); else setError(errorMessage(cause)); }
    finally { running.current = false; setBusy(false); }
  }
  return { busy, error, setError, run };
}
