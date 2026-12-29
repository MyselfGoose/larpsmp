import Link from "next/link";
import { notFound } from "next/navigation";
import { ErrorState } from "@/components/ui";
import { getTeamDetail } from "@/lib/queries";
import { formatMoney, formatRank, formatTier, playerHref, teamColor } from "@/lib/format";

export const dynamic = "force-dynamic";

export async function generateMetadata({ params }: { params: Promise<{ key: string }> }) {
  const { key } = await params;
  try {
    const detail = await getTeamDetail(decodeURIComponent(key));
    if (detail) return { title: detail.team.team_name };
  } catch {
    // fall through to default title
  }
  return { title: "Team" };
}

export default async function TeamDetailPage({ params }: { params: Promise<{ key: string }> }) {
  const { key } = await params;
  let detail;
  try {
    detail = await getTeamDetail(decodeURIComponent(key));
  } catch (error) {
    console.error("team detail failed:", error);
    return (
      <>
        <Link className="back" href="/teams">
          ← Teams
        </Link>
        <ErrorState title="Team unavailable" />
      </>
    );
  }

  if (!detail) notFound();
  const { team, roster } = detail;
  const competitors = roster.filter((r) => r.competitor);
  const spectators = roster.filter((r) => r.spectator);

  return (
    <>
      <Link className="back" href="/teams">
        ← Teams
      </Link>
      <div style={{ display: "flex", alignItems: "center", gap: 12, margin: "14px 0 6px" }}>
        <span
          className="team-dot"
          style={{ background: teamColor(team.team_color), width: 20, height: 20 }}
          aria-hidden="true"
        />
        <h1 className="page-title" style={{ margin: 0 }}>
          {team.team_name}
        </h1>
      </div>

      <div className="stat-row" style={{ marginTop: 14 }}>
        <div className="stat">
          <div className="label">Wealth rank</div>
          <div className="value">{formatRank(team.rank)}</div>
        </div>
        <div className="stat">
          <div className="label">Team wealth</div>
          <div className="value money">{formatMoney(team.wealth)}</div>
        </div>
        <div className="stat">
          <div className="label">Competitors</div>
          <div className="value num">{competitors.length}</div>
        </div>
      </div>

      <section className="section" aria-labelledby="roster">
        <div className="section-head">
          <h2 id="roster">Roster</h2>
        </div>
        {roster.length === 0 ? (
          <div className="notice">
            <h3>No members yet</h3>
          </div>
        ) : (
          <div className="board">
            <table className="standings">
              <thead>
                <tr>
                  <th scope="col">Player</th>
                  <th scope="col">Tier</th>
                  <th scope="col">Role</th>
                </tr>
              </thead>
              <tbody>
                {roster.map((m) => (
                  <tr key={m.username}>
                    <td data-area="name">
                      <Link href={playerHref(m.username)} className="name">
                        {m.username}
                      </Link>
                      {m.captain ? (
                        <span className="badge captain" style={{ marginLeft: 8 }}>
                          Captain
                        </span>
                      ) : null}
                    </td>
                    <td data-area="meta">{formatTier(m.tier)}</td>
                    <td data-area="value">
                      {m.competitor ? (
                        <span className="badge">Competitor</span>
                      ) : m.spectator ? (
                        <span className="badge spectator">Spectator</span>
                      ) : (
                        <span className="sub">—</span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {spectators.length > 0 ? (
          <p className="sub" style={{ marginTop: 10 }}>
            {spectators.length} spectator{spectators.length === 1 ? "" : "s"} do not count toward team
            wealth.
          </p>
        ) : null}
      </section>
    </>
  );
}
