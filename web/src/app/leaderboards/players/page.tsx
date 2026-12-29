import { LiveLeaderboard } from "@/components/LiveLeaderboard";
import { EmptyState, ErrorState } from "@/components/ui";
import { getPlayerStandings } from "@/lib/queries";

export const dynamic = "force-dynamic";
export const metadata = { title: "Player balances" };

export default async function PlayerLeaderboardPage() {
  let rows;
  let failed = false;
  try {
    rows = await getPlayerStandings();
  } catch (error) {
    console.error("player leaderboard failed:", error);
    failed = true;
  }

  return (
    <>
      <h1 className="page-title">Player balances</h1>
      <p className="page-sub">Every competitor ranked by current bank balance.</p>
      {failed ? (
        <ErrorState />
      ) : rows && rows.length > 0 ? (
        <LiveLeaderboard variant="players" endpoint="/api/standings/players" initialRows={rows} />
      ) : (
        <EmptyState title="No competitors yet">
          Player balances appear once competitors join the event.
        </EmptyState>
      )}
    </>
  );
}
