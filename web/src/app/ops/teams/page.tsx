import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { appQuery } from "@/lib/db-app";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Teams — Ops",
};

function formatMoney(amount: number): string {
  return `$${amount.toLocaleString()}`;
}

export default async function TeamsOpsPage() {
  await requireCapability("admin_elevated");

  const teams = await appQuery<{
    id: string;
    name: string;
    color_hex: string | null;
    captain_account_id: string | null;
    captain_username: string | null;
    member_count: string;
    wealth: string;
  }>(
    `SELECT
       t.id, t.display_name AS name, t.color AS color_hex, t.captain_account_id,
       ca.username AS captain_username,
       COUNT(tm.account_id)::text AS member_count,
       COALESCE(SUM(w.balance), 0)::text AS wealth
     FROM teams t
     LEFT JOIN accounts ca ON ca.id = t.captain_account_id
     LEFT JOIN team_memberships tm ON tm.team_id = t.id
     LEFT JOIN wallets w ON w.account_id = tm.account_id
     GROUP BY t.id, t.display_name, t.color, t.captain_account_id, ca.username
     ORDER BY t.display_name`,
  );

  const memberships = await appQuery<{
    team_id: string;
    account_id: string;
    username: string;
    tier: string | null;
    balance: string;
  }>(
    `SELECT
       tm.team_id, tm.account_id, a.username, ct.tier::text AS tier,
       COALESCE(w.balance, 0)::text AS balance
     FROM team_memberships tm
     JOIN accounts a ON a.id = tm.account_id
     LEFT JOIN competitor_tiers ct ON ct.account_id = tm.account_id
     LEFT JOIN wallets w ON w.account_id = tm.account_id
     ORDER BY ct.tier NULLS LAST, a.username`,
  );

  const membersByTeam = new Map<string, typeof memberships>();
  for (const m of memberships) {
    const list = membersByTeam.get(m.team_id) ?? [];
    list.push(m);
    membersByTeam.set(m.team_id, list);
  }

  return (
    <div className="ops-page">
      <h1>Teams</h1>
      <p className="me-subtitle">
        <Link href="/ops">&larr; Ops</Link> &middot; {teams.length} team
        {teams.length !== 1 ? "s" : ""}
      </p>

      {teams.map((team) => {
        const members = membersByTeam.get(team.id) ?? [];
        return (
          <section key={team.id} className="ops-section">
            <h2>
              <span style={team.color_hex ? { color: team.color_hex } : undefined}>
                {team.name}
              </span>
              {" — "}
              {formatMoney(parseInt(team.wealth, 10))}
            </h2>
            <p className="ops-status">
              Captain: {team.captain_username ?? "none"} &middot;{" "}
              {team.member_count} member{parseInt(team.member_count, 10) !== 1 ? "s" : ""}
            </p>

            {members.length > 0 && (
              <table className="ops-table">
                <thead>
                  <tr>
                    <th>Player</th>
                    <th>Tier</th>
                    <th className="ops-table__right">Balance</th>
                  </tr>
                </thead>
                <tbody>
                  {members.map((m) => (
                    <tr key={m.account_id}>
                      <td>
                        {m.username}
                        {m.account_id === team.captain_account_id && " (captain)"}
                      </td>
                      <td>{m.tier ?? "—"}</td>
                      <td className="ops-table__right">
                        {formatMoney(parseInt(m.balance, 10))}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>
        );
      })}
    </div>
  );
}
