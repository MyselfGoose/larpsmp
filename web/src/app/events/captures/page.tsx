import Link from "next/link";
import { EmptyState, ErrorState, TeamChip } from "@/components/ui";
import { getCaptureHistory } from "@/lib/queries";
import { formatDateTime, timeAgo } from "@/lib/format";

export const dynamic = "force-dynamic";
export const metadata = { title: "Capture history" };

export default async function CapturesPage() {
  let rows;
  let failed = false;
  try {
    rows = await getCaptureHistory();
  } catch (error) {
    console.error("captures history failed:", error);
    failed = true;
  }

  return (
    <div className="container page">
      <div className="page-head"><div><div className="crumbs"><Link href="/events">Events</Link></div><h1 className="page-title">Capture history</h1><p className="page-sub">Each completed capture point, newest first.</p></div></div>
      {failed ? (
        <ErrorState title="Capture history unavailable" />
      ) : rows && rows.length > 0 ? (
        <div className="table-wrap" tabIndex={0}>
          <table className="data-table">
            <thead>
              <tr>
                <th scope="col">Day</th>
                <th scope="col">Point</th>
                <th scope="col">Winner</th>
                <th scope="col" className="num">
                  When
                </th>
              </tr>
            </thead>
            <tbody>
              {rows.map((c) => (
                <tr key={c.capture_id}>
                  <td data-area="name">{c.day_key}</td>
                  <td data-area="meta" className="muted">
                    {c.point_id}
                  </td>
                  <td data-area="meta">
                    <TeamChip
                      name={c.winning_team_name}
                      color={c.winning_team_color}
                      slug={c.winning_team_slug}
                      id={c.winning_team_id}
                    />
                  </td>
                  <td data-area="value" className="num muted" title={formatDateTime(c.completed_at)}>
                    {timeAgo(c.completed_at)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <EmptyState title="No captures yet">
          Capture winners appear here once points are contested.
        </EmptyState>
      )}
    </div>
  );
}
