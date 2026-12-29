import { LiveLeaderboard } from "@/components/LiveLeaderboard";
import { EmptyState, ErrorState } from "@/components/ui";
import { getKillStandings } from "@/lib/queries";

export const dynamic = "force-dynamic";
export const metadata = { title: "Kill leaders" };

export default async function KillLeaderboardPage() {
  let rows;
  let failed = false;
  try {
    rows = await getKillStandings();
  } catch (error) {
    console.error("kill leaderboard failed:", error);
    failed = true;
  }

  return (
    <>
      <h1 className="page-title">Kill leaders</h1>
      <p className="page-sub">
        Competitor-versus-competitor kills only. Event kills and friendly fire don’t count.
      </p>
      {failed ? (
        <ErrorState />
      ) : rows && rows.length > 0 ? (
        <LiveLeaderboard variant="kills" endpoint="/api/standings/kills" initialRows={rows} />
      ) : (
        <EmptyState title="No kills recorded yet">
          The kill board fills in as competitors fight.
        </EmptyState>
      )}
    </>
  );
}
