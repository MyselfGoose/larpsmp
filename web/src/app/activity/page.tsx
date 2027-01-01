import { ActivityFeed } from "@/components/ActivityFeed";
import { ErrorState, PageHead } from "@/components/ui";
import { getActivityFeed } from "@/lib/queries";
import { competitionZone } from "@/lib/zone";
import { clampLimit, clampOffset, toPublicActivityItem } from "@/lib/activity";

export const dynamic = "force-dynamic";
export const metadata = { title: "Ledger" };

export default async function ActivityPage({ searchParams }: { searchParams: Promise<{ offset?: string; limit?: string }> }) {
  const sp = await searchParams;
  const offset = clampOffset(Number(sp.offset));
  const limit = clampLimit(Number(sp.limit));
  let page;
  const zone = await competitionZone();
  try {
    page = await getActivityFeed(offset, limit);
  } catch (error) {
    console.error("activity page failed:", error);
    return <div className="container page"><ErrorState title="The ledger is unavailable" /></div>;
  }
  return (
    <div className="container page">
      <PageHead title="The ledger" sub="Every public money movement, newest first. Amounts that would reveal a hidden balance are withheld. Times are shown in the competition time zone." />
      <div style={{ maxWidth: 820 }}>
        <ActivityFeed initialRows={page.rows.map(toPublicActivityItem)} offset={page.offset} limit={page.limit} hasMore={page.hasMore} timeZone={zone} />
      </div>
    </div>
  );
}
