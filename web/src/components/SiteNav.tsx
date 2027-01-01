"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { IconBoard, IconEvents, IconLedger, IconPlayers, IconTeams } from "./Icons";

const LINKS = [
  { href: "/leaderboards/teams", label: "Standings", short: "Board", Icon: IconBoard, match: ["/leaderboards"] },
  { href: "/teams", label: "Teams", short: "Teams", Icon: IconTeams, match: ["/teams"] },
  { href: "/players", label: "Players", short: "Players", Icon: IconPlayers, match: ["/players"] },
  { href: "/events", label: "Events", short: "Events", Icon: IconEvents, match: ["/events"] },
  { href: "/activity", label: "Ledger", short: "Ledger", Icon: IconLedger, match: ["/activity"] },
] as const;

function isActive(pathname: string, match: readonly string[]) {
  return match.some((m) => pathname === m || pathname.startsWith(`${m}/`));
}

/** Desktop: inline nav in the masthead. Mobile: fixed bottom tab bar. */
export function SiteNav() {
  const pathname = usePathname();
  return (
    <>
      <nav className="nav" aria-label="Primary">
        {LINKS.map((l) => (
          <Link key={l.href} href={l.href} aria-current={isActive(pathname, l.match) ? "page" : undefined}>{l.label}</Link>
        ))}
        {/* Not a tab on phones (the tab bar stays at five); the footer links it there. */}
        <Link className="nav__wide" href="/updates" aria-current={isActive(pathname, ["/updates"]) ? "page" : undefined}>Updates</Link>
      </nav>
      <nav className="tabbar" aria-label="Primary (mobile)">
        {LINKS.map(({ href, short, Icon, match }) => (
          <Link key={href} href={href} aria-current={isActive(pathname, match) ? "page" : undefined}><Icon />{short}</Link>
        ))}
      </nav>
    </>
  );
}
