import Link from "next/link";
import { LiveLeaderboard } from "@/components/LiveLeaderboard";
import { EmptyState, ErrorState } from "@/components/ui";
import { getTeamStandings } from "@/lib/queries";

// Live data: render fresh on each request, then the client keeps polling.
export const dynamic = "force-dynamic";

export default async function HomePage() {
  let teams;
  let failed = false;
  try {
    teams = await getTeamStandings();
  } catch (error) {
    console.error("home: team standings failed:", error);
    failed = true;
  }

  return (
    <>
      <section className="hero">
        <div className="eyebrow">LarpSMP money competition</div>
        <h1>Team wealth decides the win.</h1>
        <p>
          Teams compete to build the biggest combined bank. Track the live win board below, then
          dig into player balances and kill leaders.
        </p>
      </section>

      <section className="section" aria-labelledby="winboard">
        <div className="section-head">
          <h2 id="winboard">Team wealth · win board</h2>
          <Link className="link" href="/leaderboards/teams">
            Full standings →
          </Link>
        </div>
        {failed ? (
          <ErrorState />
        ) : teams && teams.length > 0 ? (
          <LiveLeaderboard variant="teams" endpoint="/api/standings/teams" initialRows={teams} />
        ) : (
          <EmptyState title="Rosters not assigned yet">
            Team standings appear here once teams and competitors are set up.
          </EmptyState>
        )}
      </section>

      <section className="section" aria-labelledby="howwin">
        <div className="section-head">
          <h2 id="howwin">How winning works</h2>
        </div>
        <div className="how">
          <div className="card">
            <h3>Build team wealth</h3>
            <p>
              Each team’s score is the combined bank balance of its competitors. The richest team
              leads the board.
            </p>
          </div>
          <div className="card">
            <h3>Earn and defend money</h3>
            <p>
              Players earn through events, captures, and combat, and lose money on death payouts.
              Every dollar counts toward the team.
            </p>
          </div>
          <div className="card">
            <h3>Climb the leaderboards</h3>
            <p>
              Individual balances and kill counts have their own boards — bragging rights on top of
              the team race.
            </p>
          </div>
        </div>
      </section>

      <section className="section">
        <div className="card-grid">
          <QuickLink href="/leaderboards/players" title="Player balances" sub="Who’s banking the most" />
          <QuickLink href="/leaderboards/kills" title="Kill leaders" sub="Top fighters" />
          <QuickLink href="/teams" title="Teams" sub="Rosters and tiers" />
          <QuickLink href="/players" title="Players" sub="Everyone in the competition" />
        </div>
      </section>
    </>
  );
}

function QuickLink({ href, title, sub }: { href: string; title: string; sub: string }) {
  return (
    <Link className="card" href={href} style={{ padding: 18 }}>
      <div className="name" style={{ fontSize: 16 }}>
        {title} →
      </div>
      <div className="sub">{sub}</div>
    </Link>
  );
}
