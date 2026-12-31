import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { Money } from "@/components/ui";
import { requireAccount } from "@/lib/dal";
import { getPlayerProfile, getTeamRoster } from "@/lib/private/player";

export const metadata: Metadata = { title: "Your team" };
export const dynamic = "force-dynamic";

export default async function TeamPage() {
  const session = await requireAccount();
  const profile = await getPlayerProfile(session.accountId);
  if (!profile?.teamId) redirect("/me");
  const roster = await getTeamRoster(profile.teamId, session.accountId);
  return (
    <div style={{ maxWidth: 760 }}>
      <p className="muted" style={{ marginBottom: 12 }}>{profile.teamName} · {roster.length} member{roster.length === 1 ? "" : "s"}. Teammates’ balances follow the same visibility rules as in-game.</p>
      <ul className="rows">
        {roster.map((m) => (
          <li key={m.accountId} className={`row${m.accountId === session.accountId ? " row--me" : ""}`} style={{ gridTemplateColumns: "minmax(0,1fr) auto" }}>
            <span className="row__who"><span>{m.username}{m.accountId === session.accountId ? " (you)" : ""}<span className="row__sub">{m.tier ? `Tier ${m.tier}` : "No tier"}{m.isCaptain ? " · Captain" : ""}</span></span></span>
            <span className="row__value"><Money value={m.balance} /></span>
          </li>
        ))}
      </ul>
    </div>
  );
}
