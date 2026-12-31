import Link from "next/link";
import { BoardTabs } from "@/components/BoardTabs";
import { LiveLeaderboard } from "@/components/LiveLeaderboard";
import { WealthChart } from "@/components/WealthChart";
import { WealthPlates } from "@/components/WealthPlates";
import { EmptyState, ErrorState, PageHead, Section } from "@/components/ui";
import { formatMoney, teamHref, teamInk } from "@/lib/format";
import { getLive, getResults, getTeamStandings, getWealthHistory } from "@/lib/queries";

export const dynamic = "force-dynamic";
export const metadata = { title: "Standings" };

export default async function TeamLeaderboardPage() {
  let d;
  try {
    const [teams, history, results, live] = await Promise.all([getTeamStandings(), getWealthHistory(), getResults(), getLive()]);
    d = { teams, history, results, live };
  } catch (error) {
    console.error("team leaderboard failed:", error);
    return <div className="container page"><ErrorState /></div>;
  }
  const tz = d.live?.timezone ?? "Europe/London";
  return (
    <div className="container page">
      <PageHead title="Standings" sub="Team wealth is the combined bank balance of each team’s competitors. Spectators don’t count."><BoardTabs current="teams" /></PageHead>

      {d.results.length > 0 ? (
        <Section title="Final result">
          <ol className="rows">
            {d.results.map((r) => (
              <li key={r.team_id}><Link className="row row--link" href={teamHref(r.team_slug, r.team_id)}>
                <span className="row__rank">{r.rank}</span>
                <span className="row__who"><span className="swatch" style={{ background: teamInk(r.team_color) }} aria-hidden="true" /><span>{r.team_name}{r.tied ? <span className="row__sub">Tied{r.tiebreak_note ? ` · ${r.tiebreak_note}` : ""}</span> : null}</span></span>
                <span className="row__value money">{formatMoney(r.wealth)}</span>
              </Link></li>
            ))}
          </ol>
        </Section>
      ) : null}

      {d.teams.length === 0 ? (
        <EmptyState title="Teams aren’t set up yet">Standings appear once teams and competitors exist.</EmptyState>
      ) : (
        <>
          <WealthPlates initial={d.teams} />
          <div className="cols section">
            <Section title="Wealth over time">
              {d.history.length > 1 ? <WealthChart points={d.history} timeZone={tz} /> : <EmptyState title="No history yet">The plugin snapshots team wealth every five minutes and after every payout; the chart starts with the second snapshot.</EmptyState>}
            </Section>
            <Section title="Ranking">
              <LiveLeaderboard variant="teams" endpoint="/api/standings/teams" initialRows={d.teams} />
            </Section>
          </div>
        </>
      )}
    </div>
  );
}
