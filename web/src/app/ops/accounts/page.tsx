import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { appQuery } from "@/lib/db-app";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Accounts — Ops",
};

export default async function AccountsPage() {
  await requireCapability("admin_elevated");

  const accounts = await appQuery<{
    id: string;
    username: string;
    email_verified: boolean;
    participation: string | null;
    team_name: string | null;
    team_color_hex: string | null;
    tier: string | null;
    is_captain: boolean;
    balance: string;
    is_admin: boolean;
    is_operator: boolean;
    is_hidden: boolean;
  }>(
    `SELECT
       a.id, a.username, a.email_verified,
       CASE WHEN ap.competitor THEN 'COMPETITOR' WHEN ap.spectator THEN 'SPECTATOR' ELSE NULL END AS participation,
       t.display_name AS team_name, t.color AS team_color_hex,
       ct.tier::text AS tier,
       COALESCE(t.captain_account_id = a.id, false) AS is_captain,
       COALESCE(w.balance, 0) AS balance,
       EXISTS(SELECT 1 FROM account_plugin_admins pa WHERE pa.account_id = a.id) AS is_admin,
       EXISTS(SELECT 1 FROM account_server_operators so WHERE so.account_id = a.id) AS is_operator,
       COALESCE(hba.account_id IS NOT NULL, false) AS is_hidden
     FROM accounts a
     LEFT JOIN account_participation ap ON ap.account_id = a.id
     LEFT JOIN team_memberships tm ON tm.account_id = a.id
     LEFT JOIN teams t ON t.id = tm.team_id
     LEFT JOIN competitor_tiers ct ON ct.account_id = a.id
     LEFT JOIN wallets w ON w.account_id = a.id
     LEFT JOIN hidden_balance_accounts hba ON hba.account_id = a.id
     ORDER BY a.username`,
  );

  return (
    <div className="ops-page">
      <h1>Accounts</h1>
      <p className="me-subtitle">
        <Link href="/ops">&larr; Ops</Link> &middot; {accounts.length} account
        {accounts.length !== 1 ? "s" : ""}
      </p>

      <table className="ops-table">
        <thead>
          <tr>
            <th>Username</th>
            <th>Role</th>
            <th>Team</th>
            <th>Tier</th>
            <th>Captain</th>
            <th className="ops-table__right">Balance</th>
            <th>Flags</th>
          </tr>
        </thead>
        <tbody>
          {accounts.map((a) => (
            <tr key={a.id}>
              <td>{a.username}</td>
              <td>{a.participation ?? "—"}</td>
              <td>
                {a.team_name ? (
                  <span style={a.team_color_hex ? { color: a.team_color_hex } : undefined}>
                    {a.team_name}
                  </span>
                ) : (
                  "—"
                )}
              </td>
              <td>{a.tier ?? "—"}</td>
              <td>{a.is_captain ? "Yes" : "—"}</td>
              <td className="ops-table__right">
                ${parseInt(a.balance, 10).toLocaleString()}
                {a.is_hidden && " 🔒"}
              </td>
              <td>
                {a.is_operator ? "OP " : ""}
                {a.is_admin && !a.is_operator ? "Admin " : ""}
                {!a.email_verified ? "Unverified" : ""}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
