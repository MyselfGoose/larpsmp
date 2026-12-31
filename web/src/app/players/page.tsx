import Link from "next/link";
import { EmptyState, ErrorState, Money, PageHead } from "@/components/ui";
import { getPlayerIndex } from "@/lib/queries";
import { formatTier, playerHref, teamInk } from "@/lib/format";

export const dynamic = "force-dynamic";
export const metadata = { title: "Players" };

export default async function PlayersPage() {
  let players;
  try {
    players = await getPlayerIndex();
  } catch (error) {
    console.error("players index failed:", error);
    return <div className="container page"><ErrorState /></div>;
  }
  const byTeam = new Map<string, typeof players>();
  for (const p of players) byTeam.set(p.team_name ?? "No team", [...(byTeam.get(p.team_name ?? "No team") ?? []), p]);
  return (
    <div className="container page">
      <PageHead title="Players" sub="Every competitor, grouped by team. Balances show only where the in-game visibility rules allow." />
      {players.length === 0 ? (
        <EmptyState title="No competitors yet">Players appear here once admins assign the roster.</EmptyState>
      ) : (
        <div className="cols--3 cols">
          {[...byTeam.entries()].map(([team, list]) => (
            <section key={team} aria-label={team}>
              <div className="section__head">
                <h2 className="section__title team-name" style={{ color: teamInk(list[0]?.team_color) }}>{team}</h2>
                <span className="section__link">{list.length} {list.length === 1 ? "player" : "players"}</span>
              </div>
              <ul className="rows">
                {list.map((p) => (
                  <li key={p.account_id}>
                    <Link className="row row--link" href={playerHref(p.username)} style={{ gridTemplateColumns: "minmax(0,1fr) auto" }}>
                      <span className="row__who"><span>{p.username}<span className="row__sub">{formatTier(p.tier)}{p.rank ? ` · No. ${p.rank} richest` : ""}</span></span></span>
                      <span className="row__value"><Money value={p.balance} /></span>
                    </Link>
                  </li>
                ))}
              </ul>
            </section>
          ))}
        </div>
      )}
    </div>
  );
}
