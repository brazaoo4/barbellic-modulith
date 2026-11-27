"use client";

import { useCallback, useEffect, useState } from "react";

// Call with a stable loader (module function or useCallback). Keep the previous
// result on same-resource refresh; a new key must never display the old record.
export function useResource<T>(load: () => Promise<T>) {
  const [version, setVersion] = useState(0);
  const [result, setResult] = useState<{ load: typeof load; version: number; data?: T; error?: Error }>();
  useEffect(() => {
    let active = true;
    async function read() {
      if (!active) return;
      try {
        const data = await load();
        if (active) setResult({ load, version, data });
      } catch (error) {
        if (active) setResult({ load, version, error: error instanceof Error ? error : new Error("Request failed") });
      }
    }
    void Promise.resolve().then(read);
    return () => { active = false; };
  }, [load, version]);
  const reload = useCallback(() => setVersion((value) => value + 1), []);
  const setData = useCallback((data: T) => setResult({ load, version, data }), [load, version]);
  const current = result?.load === load ? result : undefined;
  return { data: current?.data, error: current?.version === version ? current.error : undefined, pending: current?.version !== version, reload, setData };
}
