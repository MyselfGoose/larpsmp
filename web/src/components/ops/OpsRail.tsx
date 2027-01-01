"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";

const GROUPS = [
  { label: "Console", links: [["/ops", "Overview"], ["/ops/audit", "Audit log"], ["/ops/commands", "Commands"], ["/ops/admins", "Administrators"]] },
  { label: "People", links: [["/ops/accounts", "Accounts"], ["/ops/teams", "Teams"]] },
  { label: "Money", links: [["/ops/economy", "Economy"]] },
  { label: "Events", links: [["/ops/events/capture", "Capture"], ["/ops/events/auction", "Auction"], ["/ops/events/ace-hunt", "Ace Hunt"], ["/ops/events/gladiator", "Gladiators"], ["/ops/events/finale", "Finale"]] },
  { label: "Competition", links: [["/ops/schedule", "Schedule & cutoff"]] },
] as const;

export function OpsRail({ operator = false }: { operator?: boolean }) {
  const pathname = usePathname();
  return (
    <nav className="rail" aria-label="Operations">
      {GROUPS.map((g) => ({ ...g, links: g.label === "Competition" && operator ? [...g.links, ["/ops/policy", "Policy"] as const] : g.links })).map((g) => (
        <div key={g.label}>
          <div className="rail__group">{g.label}</div>
          {g.links.map(([href, label]) => (
            <Link key={href} href={href} aria-current={pathname === href ? "page" : undefined}>{label}</Link>
          ))}
        </div>
      ))}
    </nav>
  );
}
