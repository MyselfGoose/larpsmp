import Link from "next/link";
import { ActivityFeed } from "@/components/ActivityFeed";
import { EmptyState, ErrorState } from "@/components/ui";
import { getActivityFeed } from "@/lib/queries";
import { clampLimit, clampOffset, toPublicActivityItem } from "@/lib/activity";

export const dynamic = "force-dynamic";
export const metadata = { title: "Activity" };

export default async function ActivityPage({
  searchParams,
}: {
  searchParams: Promise<{ offset?: string; limit?: string }>;
}) {
  const sp = await searchParams;
  const offset = clampOffset(Number(sp.offset));
  const limit = clampLimit(Number(sp.limit));

  let page;
  let failed = false;
  try {
    page = await getActivityFeed(offset, limit);
  } catch (error) {
    console.error("activity page failed:", error);
    failed = true;
  }

  return (
    <>
      <Link className="back" href="/events">
        ← Events
      </Link>
      <h1 className="page-title">Activity feed</h1>
      <p className="page-sub">Recent money movement across the competition. Times are UTC.</p>
      {failed ? (
        <ErrorState title="Activity feed unavailable" />
      ) : page && (page.rows.length > 0 || offset > 0) ? (
        <ActivityFeed
          initialRows={page.rows.map(toPublicActivityItem)}
          offset={page.offset}
          limit={page.limit}
          hasMore={page.hasMore}
        />
      ) : (
        <EmptyState title="No activity yet">
          Payments, rewards, and other money movements will show up here.
        </EmptyState>
      )}
    </>
  );
}
