"use client";

import { usePathname } from "next/navigation";
import { AuthProvider } from "./AuthProvider";

export function SessionBoundary({ children }: { children: React.ReactNode }) {
  const pathname = usePathname();
  return pathname === "/offline" ? children : <AuthProvider>{children}</AuthProvider>;
}
