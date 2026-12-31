import type { Metadata } from "next";
import { requireAccount } from "@/lib/dal";
import { getPlayerProfile, getTeamRoster } from "@/lib/private/player";
import { redirect } from "next/navigation";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Team Roster",
};

function formatMoney(amount: number): string {
  return `$${amount.toLocaleString()}`;
}

export default async function TeamPage() {
  const session = await requireAccount();
  const profile = await getPlayerProfile(session.accountId);

  if (!profile?.teamId) {
    redirect("/me");
  }

  const roster = await getTeamRoster(profile.teamId, session.accountId);

  return (
    <div className="me-page">
      <h1>
        <span style={profile.teamColorHex ? { color: profile.teamColorHex } : undefined}>
          {profile.teamName}
        </span>{" "}
        Roster
      </h1>
      <p className="me-subtitle">
        <Link href="/me">&larr; Dashboard</Link> &middot; {roster.length} member
        {roster.length !== 1 ? "s" : ""}
      </p>

      <table className="ops-table">
        <thead>
          <tr>
            <th>Player</th>
            <th>Tier</th>
            <th>Role</th>
            <th className="ops-table__right">Balance</th>
          </tr>
        </thead>
        <tbody>
          {roster.map((m) => (
            <tr key={m.accountId}>
              <td>
                {m.username}
                {m.accountId === session.accountId && " (you)"}
              </td>
              <td>{m.tier ?? "—"}</td>
              <td>{m.isCaptain ? "Captain" : "—"}</td>
              <td className="ops-table__right">
                {m.balanceVisible ? formatMoney(m.balance!) : "Hidden"}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
