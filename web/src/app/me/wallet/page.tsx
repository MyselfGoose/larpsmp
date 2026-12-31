import type { Metadata } from "next";
import { requireAccount } from "@/lib/dal";
import { getWalletHistory } from "@/lib/private/player";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Wallet History",
};

function formatMoney(amount: number): string {
  return amount >= 0 ? `+$${amount.toLocaleString()}` : `-$${Math.abs(amount).toLocaleString()}`;
}

function typeLabel(type: string): string {
  const labels: Record<string, string> = {
    STARTING_BALANCE: "Starting balance",
    ADMIN_ADD: "Admin give",
    ADMIN_REMOVE: "Admin take",
    ADMIN_SET: "Admin set",
    KILL_REWARD: "Kill reward",
    DEATH_PENALTY: "Death penalty",
    TEAM_KILL_SHARE: "Kill share",
    PAY: "Payment sent",
    PAY_RECEIVE: "Payment received",
    CAPTURE_REWARD: "Capture reward",
    RESCUE_REWARD: "Rescue reward",
    AUCTION_BID: "Auction bid",
    AUCTION_REFUND: "Auction refund",
    AUCTION_PAYMENT: "Auction payment",
    GLADIATOR_REWARD: "Gladiator reward",
    FINALE_KIT: "Finale kit",
    FINALE_EGG_REWARD: "Egg reward",
    ACE_HUNT_REWARD: "Ace Hunt reward",
  };
  return labels[type] ?? type.replace(/_/g, " ").toLowerCase();
}

export default async function WalletPage() {
  const session = await requireAccount();
  const { entries, total } = await getWalletHistory(session.accountId);

  return (
    <div className="me-page">
      <h1>Wallet History</h1>
      <p className="me-subtitle">
        <Link href="/me">&larr; Dashboard</Link> &middot; {total} transaction{total !== 1 ? "s" : ""}
      </p>

      {entries.length === 0 ? (
        <p className="me-empty">No transactions yet.</p>
      ) : (
        <table className="ops-table">
          <thead>
            <tr>
              <th>Time</th>
              <th>Type</th>
              <th className="ops-table__right">Amount</th>
              <th className="ops-table__right">Balance</th>
              <th>Reason</th>
            </tr>
          </thead>
          <tbody>
            {entries.map((entry) => (
              <tr key={entry.id}>
                <td>{new Date(entry.createdAt).toLocaleString()}</td>
                <td>{typeLabel(entry.type)}</td>
                <td className="ops-table__right">{formatMoney(entry.amount)}</td>
                <td className="ops-table__right">
                  {entry.balanceAfter !== null ? `$${entry.balanceAfter.toLocaleString()}` : "—"}
                </td>
                <td>{entry.reason ?? "—"}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  );
}
