"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { Dumbbell, LayoutGrid, MessageSquare, Scale, Settings2 } from "lucide-react";

const primaryLinks = [
  { href: "/", label: "Home", Icon: LayoutGrid },
  { href: "/workouts", label: "Workouts", Icon: Dumbbell },
  { href: "/coach", label: "Coach", Icon: MessageSquare },
  { href: "/settings", label: "Settings", Icon: Settings2 },
];

const desktopLinks = [
  { href: "/", label: "Home", Icon: LayoutGrid },
  { href: "/workouts", label: "Workouts", Icon: Dumbbell },
  { href: "/body", label: "Body", Icon: Scale },
  { href: "/coach", label: "Coach", Icon: MessageSquare },
  { href: "/settings", label: "Settings", Icon: Settings2 },
];

export function NavLinks({ includeBody = false }: { includeBody?: boolean }) {
  const path = usePathname();
  const items = includeBody ? desktopLinks : primaryLinks;
  return items.map(({ href, label, Icon }) => {
    const active = path === href || (href !== "/" && path.startsWith(`${href}/`))
      || (href === "/workouts" && path.startsWith("/exercises/"));
    return <Link key={href} href={href} aria-current={active ? "page" : undefined} className={`nav-link ${active ? "active" : ""}`}>
      <Icon aria-hidden size={18} />{label}
    </Link>;
  });
}

export function FloatingDock() {
  return <nav aria-label="Main navigation" className="mobile-dock glass-panel"><NavLinks /></nav>;
}
