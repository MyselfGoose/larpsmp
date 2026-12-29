import Link from "next/link";
import { EmptyState, ErrorState, RankBadge, TeamChip } from "@/components/ui";
import { getPlayerIndex } from "@/lib/queries";
import { formatMoney, formatTier, playerHref } from "@/lib/format";

export const dynamic = "force-dynamic";
export const metadata = { title: "Players" };

export default async function PlayersPage() {
  let players;
  let failed = false;
  try {
    players = await getPlayerIndex();
  } catch (error) {
    console.error("players index failed:", error);
    failed = true;
  }

  return (
    <>
      <h1 className="page-title">Players</h1>
      <p className="page-sub">Every competitor in the event. Select a player for their profile.</p>
      {failed ? (
        <ErrorState />
      ) : players && players.length > 0 ? (
        <div className="board">
          <table className="standings">
            <thead>
              <tr>
                <th scope="col" style={{ width: 70 }}>
                  Rank
                </th>
                <th scope="col">Player</th>
                <th scope="col">Team</th>
                <th scope="col" className="right">
                  Balance
                </th>
              </tr>
            </thead>
            <tbody>
              {players.map((p) => (
                <tr key={p.account_id}>
                  <td data-area="rank">
                    <RankBadge rank={p.rank} />
                  </td>
                  <td data-area="name">
                    <Link href={playerHref(p.username)} className="name">
                      {p.username}
                    </Link>
                    <div className="sub">{formatTier(p.tier)}</div>
                  </td>
                  <td data-area="meta">
                    <TeamChip
                      name={p.team_name}
                      color={p.team_color}
                      slug={p.team_slug}
                      id={p.team_id}
                    />
                  </td>
                  <td data-area="value" className="right money">
                    {formatMoney(p.balance)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <EmptyState title="No competitors yet">
          Players appear here once the roster is set.
        </EmptyState>
      )}
    </>
  );
}
