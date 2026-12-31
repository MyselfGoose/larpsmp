import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { appQuery } from "@/lib/db-app";
import { MoneyForm } from "./MoneyForm";

export const metadata: Metadata = {
  title: "Economy — Operations",
};

async function getAccountsWithBalances() {
  return appQuery<{ id: string; username: string; balance: number; team_name: string | null }>(
    `SELECT pa.id, pa.username, COALESCE(w.balance, 0) AS balance, pa.team_name
     FROM private_accounts pa
     LEFT JOIN wallets w ON w.account_id = pa.id
     WHERE pa.competitor = true OR pa.spectator = true
     ORDER BY pa.username`,
  );
}

export default async function EconomyPage() {
  await requireCapability("admin_elevated");
  const accounts = await getAccountsWithBalances();

  const totalWealth = accounts.reduce((sum, a) => sum + a.balance, 0);

  return (
    <div className="ops-page">
      <h1>Economy</h1>

      <section className="ops-section">
        <h2>Balances</h2>
        <p>Total wealth: <strong>${totalWealth.toLocaleString()}</strong></p>
        <table className="ops-table">
          <thead>
            <tr>
              <th>Player</th>
              <th>Team</th>
              <th className="ops-table__right">Balance</th>
            </tr>
          </thead>
          <tbody>
            {accounts.map((a) => (
              <tr key={a.id}>
                <td>{a.username}</td>
                <td>{a.team_name ?? "—"}</td>
                <td className="ops-table__right">${a.balance.toLocaleString()}</td>
              </tr>
            ))}
            {accounts.length === 0 && (
              <tr>
                <td colSpan={3}>No participant accounts found.</td>
              </tr>
            )}
          </tbody>
        </table>
      </section>

      <section className="ops-section">
        <h2>Money Command</h2>
        <MoneyForm
          accounts={accounts.map((a) => ({
            id: a.id,
            username: a.username,
            balance: a.balance,
            teamName: a.team_name,
          }))}
        />
      </section>
    </div>
  );
}
