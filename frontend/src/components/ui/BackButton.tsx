"use client";

import { useEffect } from "react";
import { usePathname, useRouter } from "next/navigation";
import { ArrowLeft } from "lucide-react";

let trackedDepth = 0;
let lastPathname: string | null = null;

export function NavigationTracker() {
  const pathname = usePathname();
  useEffect(() => {
    if (lastPathname !== null && lastPathname !== pathname) {
      trackedDepth += 1;
    }
    lastPathname = pathname;
  }, [pathname]);
  return null;
}

export function BackButton({
  fallbackHref,
  label = "Go back",
}: {
  fallbackHref: string;
  label?: string;
}) {
  const router = useRouter();
  return (
    <button
      type="button"
      className="icon-button"
      aria-label={label}
      onClick={() => {
        if (trackedDepth > 0) {
          trackedDepth = Math.max(0, trackedDepth - 1);
          router.back();
        } else {
          router.push(fallbackHref);
        }
      }}
    >
      <ArrowLeft size={18} />
    </button>
  );
}
