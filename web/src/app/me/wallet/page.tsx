import type { Metadata } from "next";
import Link from "next/link";
import { EmptyState } from "@/components/ui";
import { requireAccount } from "@/lib/dal";
import { formatMoney } from "@/lib/format";
import { competitionZone, } from "@/lib/zone";
import { walletLabel } from "@/lib/wallet-labels";
import { getWalletHistory } from "@/lib/private/player";

export const metadata: Metadata = { title: "Wallet" };
export const dynamic = "force-dynamic";

const PAGE = 50;

export default async function WalletPage({ searchParams }: { searchParams: Promise<{ page?: string }> }) {
  const session = await requireAccount();
  const page = Math.max(0, Math.min(1000, Number.parseInt((await searchParams).page ?? "0", 10) || 0));
  const { entries, total } = await getWalletHistory(session.accountId, PAGE, page * PAGE);
  const zone = await competitionZone();
  if (total === 0) return <EmptyState title="No transactions yet">Your starting balance, kills, deaths and rewards appear here as the plugin records them.</EmptyState>;
  return (
    <>
      <p className="muted" style={{ marginBottom: 12 }}>{total} transaction{total === 1 ? "" : "s"} · newest first · times in {zone.replace(/_/g, " ")}</p>
      <div className="table-wrap" tabIndex={0}>
        <table className="data-table">
          <thead><tr><th scope="col">When</th><th scope="col">What</th><th scope="col">With</th><th scope="col" className="num">Change</th><th scope="col" className="num">Balance</th><th scope="col">Note</th></tr></thead>
          <tbody>
            {entries.map((e) => (
              <tr key={e.id}>
                <td className="num" style={{ textAlign: "left" }}>{new Date(e.createdAt).toLocaleString("en-GB", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit", timeZone: zone })}</td>
                <td>{walletLabel(e.type)}</td>
                <td>{e.counterparty ?? <span className="muted">—</span>}</td>
                <td className={`num ledger__amt ${e.delta < 0 ? "ledger__amt--out" : e.delta > 0 ? "ledger__amt--in" : ""}`}>{e.delta > 0 ? "+" : e.delta < 0 ? "−" : ""}{formatMoney(Math.abs(e.delta))}</td>
                <td className="num">{e.balanceAfter != null ? formatMoney(e.balanceAfter) : <span className="muted">—</span>}</td>
                <td>{e.reason ?? <span className="muted">—</span>}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <nav aria-label="Wallet pages" style={{ display: "flex", justifyContent: "space-between", marginTop: 16 }}>
        {page > 0 ? <Link className="button" href={`/me/wallet?page=${page - 1}`}>Newer</Link> : <span />}
        {(page + 1) * PAGE < total ? <Link className="button" href={`/me/wallet?page=${page + 1}`}>Older</Link> : <span />}
      </nav>
    </>
  );
}
