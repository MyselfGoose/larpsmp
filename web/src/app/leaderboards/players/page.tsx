import { BoardTabs } from "@/components/BoardTabs";
import { LiveLeaderboard } from "@/components/LiveLeaderboard";
import { EmptyState, ErrorState, PageHead } from "@/components/ui";
import { getSession } from "@/lib/session";
import { getPlayerStandings } from "@/lib/queries";

export const dynamic = "force-dynamic";
export const metadata = { title: "Player balances" };

export default async function Page() {
  let rows;
  try {
    rows = await getPlayerStandings();
  } catch (error) {
    console.error("players leaderboard failed:", error);
    return <div className="container page"><ErrorState /></div>;
  }
  const me = (await getSession().catch(() => null))?.username;
  return (
    <div className="container page">
      <PageHead title="Player balances" sub="Individual balances, where the in-game visibility rules allow them. Hidden balances are left out."><BoardTabs current="players" /></PageHead>
      {rows.length > 0 ? (
        <div style={{ maxWidth: 760 }}><LiveLeaderboard variant="players" endpoint="/api/standings/players" initialRows={rows} highlight={me} /></div>
      ) : (
        <EmptyState title="No public balances">Balances appear here once competitors exist and visibility allows them.</EmptyState>
      )}
    </div>
  );
}
