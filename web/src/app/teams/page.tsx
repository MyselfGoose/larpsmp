import Link from "next/link";
import { SeriesMark } from "@/components/SeriesMark";
import { EmptyState, ErrorState, Money, PageHead } from "@/components/ui";
import { getTeamCards } from "@/lib/queries";
import { ordinal, teamHref, teamInk } from "@/lib/format";

export const dynamic = "force-dynamic";
export const metadata = { title: "Teams" };

export default async function TeamsPage() {
  let teams;
  try {
    teams = await getTeamCards();
  } catch (error) {
    console.error("teams index failed:", error);
    return <div className="container page"><ErrorState /></div>;
  }
  return (
    <div className="container page">
      <PageHead title="Teams" sub="Each team is a series of the bank’s notes. Its wealth is the sum of its competitors’ balances." />
      {teams.length === 0 ? (
        <EmptyState title="No teams yet">Teams appear here once admins create them.</EmptyState>
      ) : (
        <div className="plates plates--even" style={{ "--n": Math.min(teams.length, 3) } as React.CSSProperties}>
          {teams.map((t) => (
            <Link key={t.team_id} href={teamHref(t.team_slug, t.team_id)} className="plate" style={{ minHeight: 260 }}>
              <span className="plate__mark"><SeriesMark seed={t.team_slug} color={teamInk(t.team_color)} size={200} /></span>
              <span className="plate__series">{t.rank ? `${ordinal(t.rank)} place` : "Totals hidden"}</span>
              <span className="plate__name" style={{ color: teamInk(t.team_color) }}>{t.team_name}</span>
              <span className="plate__meta" style={{ marginTop: "auto" }}>{t.competitor_count} competitor{t.competitor_count === 1 ? "" : "s"}{t.member_count > t.competitor_count ? ` · ${t.member_count - t.competitor_count} spectator${t.member_count - t.competitor_count === 1 ? "" : "s"}` : ""}</span>
              <span className="figure" style={{ fontSize: "2.25rem", marginTop: 8 }}><Money value={t.wealth} /></span>
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}
