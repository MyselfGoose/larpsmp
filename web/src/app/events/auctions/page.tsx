import Link from "next/link";
import { EmptyState, ErrorState, TeamChip } from "@/components/ui";
import { getAuctionLots } from "@/lib/queries";
import { formatDateTime, formatMoney, humanizeToken, playerHref } from "@/lib/format";

export const dynamic = "force-dynamic";
export const metadata = { title: "Auctions" };

export default async function AuctionsPage() {
  let rows;
  let failed = false;
  try {
    rows = await getAuctionLots();
  } catch (error) {
    console.error("auctions history failed:", error);
    failed = true;
  }

  return (
    <div className="container page">
      <div className="page-head"><div><div className="crumbs"><Link href="/events">Events</Link></div><h1 className="page-title">Auctions</h1><p className="page-sub">Lot outcomes — winner and amount. Item contents stay a mystery.</p></div></div>
      {failed ? (
        <ErrorState title="Auction history unavailable" />
      ) : rows && rows.length > 0 ? (
        <div className="table-wrap" tabIndex={0}>
          <table className="data-table">
            <thead>
              <tr>
                <th scope="col">Lot</th>
                <th scope="col">Winner</th>
                <th scope="col" className="num">
                  Amount
                </th>
                <th scope="col" className="num">
                  Status
                </th>
              </tr>
            </thead>
            <tbody>
              {rows.map((l) => {
                const when = l.closed_at ?? l.opened_at;
                const amount = l.owed_amount ?? l.high_bid;
                return (
                  <tr key={l.lot_id}>
                    <td data-area="name">
                      <span className="name">Lot #{l.lot_number}</span>
                      {l.theme ? <div className="muted">{l.theme}</div> : null}
                    </td>
                    <td data-area="meta">
                      {l.winner_username ? (
                        <>
                          <Link href={playerHref(l.winner_username)} className="name">
                            {l.winner_username}
                          </Link>
                          <div className="muted">
                            <TeamChip
                              name={l.winner_team_name}
                              color={l.winner_team_color}
                              slug={l.winner_team_slug}
                              link={false}
                            />
                          </div>
                        </>
                      ) : (
                        <span className="muted">No winner</span>
                      )}
                    </td>
                    <td data-area="value" className="num money">
                      {amount == null ? "—" : formatMoney(amount)}
                    </td>
                    <td
                      data-area="value"
                      className="num"
                      title={when ? formatDateTime(when) : undefined}
                    >
                      <span className="badge">{humanizeToken(l.status)}</span>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      ) : (
        <EmptyState title="No auctions yet">
          Auction lots appear here once an auction runs.
        </EmptyState>
      )}
    </div>
  );
}
