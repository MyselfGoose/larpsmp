import { BoardTabs } from "@/components/BoardTabs";
import { LiveLeaderboard } from "@/components/LiveLeaderboard";
import { EmptyState, ErrorState, PageHead } from "@/components/ui";
import { getSession } from "@/lib/session";
import { getKillStandings } from "@/lib/queries";

export const dynamic = "force-dynamic";
export const metadata = { title: "Kill leaders" };

export default async function Page() {
  let rows;
  try {
    rows = await getKillStandings();
  } catch (error) {
    console.error("kills leaderboard failed:", error);
    return <div className="container page"><ErrorState /></div>;
  }
  const me = (await getSession().catch(() => null))?.username;
  return (
    <div className="container page">
      <PageHead title="Kill leaders" sub="Competitor-on-competitor kills outside events. Event kills and friendly fire don’t count here."><BoardTabs current="kills" /></PageHead>
      {rows.length > 0 ? (
        <div style={{ maxWidth: 760 }}><LiveLeaderboard variant="kills" endpoint="/api/standings/kills" initialRows={rows} highlight={me} /></div>
      ) : (
        <EmptyState title="No kills yet">The first death payout puts someone on this board.</EmptyState>
      )}
    </div>
  );
}
