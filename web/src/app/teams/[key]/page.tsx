import Link from "next/link";
import { notFound } from "next/navigation";
import { SeriesMark } from "@/components/SeriesMark";
import { ErrorState, Money, PageHead, Section } from "@/components/ui";
import { getTeamDetail } from "@/lib/queries";
import { formatMoney, formatTier, ordinal, playerHref, teamInk } from "@/lib/format";

export const dynamic = "force-dynamic";

export async function generateMetadata({ params }: { params: Promise<{ key: string }> }) {
  try {
    const detail = await getTeamDetail(decodeURIComponent((await params).key));
    if (detail) return { title: detail.team.team_name };
  } catch { /* default title */ }
  return { title: "Team" };
}

export default async function TeamDetailPage({ params }: { params: Promise<{ key: string }> }) {
  let detail;
  try {
    detail = await getTeamDetail(decodeURIComponent((await params).key));
  } catch (error) {
    console.error("team detail failed:", error);
    return <div className="container page"><ErrorState title="Team unavailable" /></div>;
  }
  if (!detail) notFound();
  const { team, roster } = detail;
  const competitors = roster.filter((r) => r.competitor);
  const spectators = roster.filter((r) => r.spectator && !r.competitor);
  const ink = teamInk(team.team_color);
  return (
    <div className="container page">
      <PageHead title={team.team_name} crumbs={<Link href="/teams">Teams</Link>} sub={team.rank ? `${ordinal(team.rank)} place${team.rank > 1 && team.gap_to_leader != null ? ` · ${formatMoney(team.gap_to_leader)} behind the leader` : ""}` : "Team totals are hidden right now"}>
        <SeriesMark seed={team.team_slug} color={ink} size={96} />
      </PageHead>
      <div className="cols">
        <Section title="Roster">
          {roster.length === 0 ? (
            <div className="notice"><h3>No members yet</h3><p>Admins assign players to teams from the operations centre.</p></div>
          ) : (
            <ul className="rows">
              {[...competitors, ...spectators].map((m) => (
                <li key={m.username}>
                  <Link className="row row--link" href={playerHref(m.username)} style={{ gridTemplateColumns: "minmax(0,1fr) auto" }}>
                    <span className="row__who"><span>{m.username}<span className="row__sub">{m.competitor ? formatTier(m.tier) : "Spectator · doesn’t count toward wealth"}</span></span></span>
                    <span className="row__value">{m.captain ? <span className="chip chip--neutral">Captain</span> : null}</span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </Section>
        <Section title="Team wealth">
          <p className="figure"><Money value={team.wealth} /></p>
          <dl className="kv" style={{ marginTop: 16 }}>
            <div><dt>Competitors</dt><dd className="num">{competitors.length}</dd></div>
            <div><dt>Captain</dt><dd>{roster.find((r) => r.captain)?.username ?? <span className="muted">Not chosen</span>}</dd></div>
          </dl>
        </Section>
      </div>
    </div>
  );
}
