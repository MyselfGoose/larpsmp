import { LiveLeaderboard } from "@/components/LiveLeaderboard";
import { EmptyState, ErrorState } from "@/components/ui";
import { getTeamStandings } from "@/lib/queries";

export const dynamic = "force-dynamic";
export const metadata = { title: "Team standings" };

export default async function TeamLeaderboardPage() {
  let rows;
  let failed = false;
  try {
    rows = await getTeamStandings();
  } catch (error) {
    console.error("team leaderboard failed:", error);
    failed = true;
  }

  return (
    <>
      <h1 className="page-title">Team wealth standings</h1>
      <p className="page-sub">Combined competitor bank balance per team — the competition win board.</p>
      {failed ? (
        <ErrorState />
      ) : rows && rows.length > 0 ? (
        <LiveLeaderboard variant="teams" endpoint="/api/standings/teams" initialRows={rows} />
      ) : (
        <EmptyState title="Rosters not assigned yet">
          Team standings appear once teams and competitors exist.
        </EmptyState>
      )}
    </>
  );
}
