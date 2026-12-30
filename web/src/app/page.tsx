import Link from "next/link";
import { LiveLeaderboard } from "@/components/LiveLeaderboard";
import { EmptyState, ErrorState } from "@/components/ui";
import { getTeamStandings } from "@/lib/queries";

// Live data: render fresh on each request, then the client keeps polling.
export const dynamic = "force-dynamic";

const HEADLINE = "Team wealth decides the win.";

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
        <h1 data-text={HEADLINE}>{HEADLINE}</h1>
        <p className="lead">
          Twelve players, three teams, one bank that decides it all. The richest team takes the
          war — track the live board, then dig into player balances and kill leaders.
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
          <h2 id="howwin">How the war is won</h2>
        </div>
        <div className="ledger-notes">
          <div className="ledger-note">
            <span className="mark">Team wealth</span>
            <h3>The bank is the score</h3>
            <p>
              Each team’s standing is the combined bank balance of its competitors. The richest
              team leads the board — nothing else counts toward the win.
            </p>
          </div>
          <div className="ledger-note">
            <span className="mark">Earn &amp; defend</span>
            <h3>Every dollar is contested</h3>
            <p>
              Players earn through events, captures and combat, and bleed money on death payouts.
              Hold what you take; a bad fight moves the board.
            </p>
          </div>
          <div className="ledger-note">
            <span className="mark">Bragging rights</span>
            <h3>Your own leaderboards</h3>
            <p>
              Individual balances and kill counts keep their own rankings — personal glory stacked
              on top of the team race.
            </p>
          </div>
        </div>
      </section>

      <section className="section" aria-labelledby="explore">
        <div className="section-head">
          <h2 id="explore">The rest of the record</h2>
        </div>
        <div className="index-list">
          <IndexLink href="/leaderboards/players" title="Player balances" sub="Who’s banking the most" />
          <IndexLink href="/leaderboards/kills" title="Kill leaders" sub="Top fighters by eliminations" />
          <IndexLink href="/teams" title="Teams" sub="Rosters, captains and tiers" />
          <IndexLink href="/events" title="Events" sub="Captures, auctions, the finale" />
        </div>
      </section>
    </>
  );
}

function IndexLink({ href, title, sub }: { href: string; title: string; sub: string }) {
  return (
    <Link className="index-item" href={href}>
      <span>
        <span className="idx-title">{title}</span>
        <span className="idx-sub" style={{ display: "block" }}>
          {sub}
        </span>
      </span>
      <span className="idx-arrow" aria-hidden="true">
        →
      </span>
    </Link>
  );
}
