"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";

export function MeTabs({ hasTeam, isAdmin }: { hasTeam: boolean; isAdmin: boolean }) {
  const pathname = usePathname();
  const tabs = [
    { href: "/me", label: "Overview" },
    { href: "/me/wallet", label: "Wallet" },
    { href: "/me/kills", label: "Kills" },
    ...(hasTeam ? [{ href: "/me/team", label: "Team" }] : []),
    { href: "/me/security", label: "Security" },
    ...(isAdmin ? [{ href: "/ops", label: "Operations" }] : []),
  ];
  return (
    <nav className="subnav" aria-label="Your portal">
      {tabs.map((t) => (
        <Link key={t.href} href={t.href} aria-current={pathname === t.href ? "page" : undefined}>{t.label}</Link>
      ))}
    </nav>
  );
}
