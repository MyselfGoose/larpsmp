import Link from "next/link";
import { EmptyState, ErrorState } from "@/components/ui";
import { getTeamCards } from "@/lib/queries";
import { formatMoney, formatRank, teamColor, teamHref } from "@/lib/format";

export const dynamic = "force-dynamic";
export const metadata = { title: "Teams" };

export default async function TeamsPage() {
  let teams;
  let failed = false;
  try {
    teams = await getTeamCards();
  } catch (error) {
    console.error("teams index failed:", error);
    failed = true;
  }

  return (
    <>
      <h1 className="page-title">Teams</h1>
      <p className="page-sub">Each team’s wealth rank and roster size.</p>
      {failed ? (
        <ErrorState />
      ) : teams && teams.length > 0 ? (
        <div className="card-grid">
          {teams.map((t) => (
            <Link key={t.team_id} className="card" href={teamHref(t.team_slug, t.team_id)} style={{ padding: 18 }}>
              <div style={{ display: "flex", alignItems: "center", gap: 10, marginBottom: 10 }}>
                <span
                  className="team-dot"
                  style={{ background: teamColor(t.team_color), width: 16, height: 16 }}
                  aria-hidden="true"
                />
                <span className="name" style={{ fontSize: 18 }}>
                  {t.team_name}
                </span>
                <span className="badge" style={{ marginLeft: "auto" }}>
                  {formatRank(t.rank)}
                </span>
              </div>
              <div className="stat-row">
                <div>
                  <div className="sub">Wealth</div>
                  <div className="money" style={{ fontSize: 20 }}>
                    {formatMoney(t.wealth)}
                  </div>
                </div>
                <div>
                  <div className="sub">Competitors</div>
                  <div className="num" style={{ fontSize: 20, fontWeight: 700 }}>
                    {t.competitor_count}
                  </div>
                </div>
              </div>
            </Link>
          ))}
        </div>
      ) : (
        <EmptyState title="No teams yet">Teams show up here once they’re created.</EmptyState>
      )}
    </>
  );
}
