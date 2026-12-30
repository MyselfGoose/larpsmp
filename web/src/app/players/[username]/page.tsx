import Link from "next/link";
import { notFound } from "next/navigation";
import { ErrorState, TeamChip } from "@/components/ui";
import { getPlayerDetail } from "@/lib/queries";
import {
  activityLabel,
  formatMoneyOrHidden,
  formatRank,
  formatTier,
  timeAgo,
} from "@/lib/format";

export const dynamic = "force-dynamic";

export async function generateMetadata({ params }: { params: Promise<{ username: string }> }) {
  const { username } = await params;
  return { title: decodeURIComponent(username) };
}

export default async function PlayerProfilePage({
  params,
}: {
  params: Promise<{ username: string }>;
}) {
  const { username } = await params;
  const name = decodeURIComponent(username);
  let detail;
  try {
    detail = await getPlayerDetail(name);
  } catch (error) {
    console.error("player profile failed:", error);
    return (
      <>
        <Link className="back" href="/players">
          ← Players
        </Link>
        <ErrorState title="Player unavailable" />
      </>
    );
  }

  if (!detail) notFound();
  const { player, kills, killRank, activity } = detail;

  return (
    <>
      <Link className="back" href="/players">
        ← Players
      </Link>
      <h1 className="page-title">{player.username}</h1>
      <div className="page-sub" style={{ display: "flex", gap: 10, alignItems: "center" }}>
        <TeamChip
          name={player.team_name}
          color={player.team_color}
          slug={player.team_slug}
          id={player.team_id}
        />
        <span>·</span>
        <span>{formatTier(player.tier)}</span>
      </div>

      <div className="stat-row" style={{ marginTop: 16 }}>
        <div className="stat">
          <div className="label">Balance</div>
          <div className="value money">{formatMoneyOrHidden(player.balance)}</div>
        </div>
        <div className="stat">
          <div className="label">Money rank</div>
          <div className="value">{player.rank != null ? formatRank(player.rank) : "—"}</div>
        </div>
        <div className="stat">
          <div className="label">Kills</div>
          <div className="value num">{kills}</div>
        </div>
        <div className="stat">
          <div className="label">Kill rank</div>
          <div className="value">{killRank ? formatRank(killRank) : "—"}</div>
        </div>
      </div>

      <section className="section" aria-labelledby="activity">
        <div className="section-head">
          <h2 id="activity">Recent activity</h2>
          <Link className="link" href="/events">
            All events →
          </Link>
        </div>
        {activity.length === 0 ? (
          <div className="notice">
            <h3>No public activity yet</h3>
          </div>
        ) : (
          <div className="board">
            <table className="standings">
              <thead>
                <tr>
                  <th scope="col">Event</th>
                  <th scope="col">With</th>
                  <th scope="col" className="right">
                    Amount
                  </th>
                  <th scope="col" className="right">
                    When
                  </th>
                </tr>
              </thead>
              <tbody>
                {activity.map((a) => {
                  // Kill rows carry the killer as destination and the victim separately.
                  const counterpart =
                    a.victim_username === player.username
                      ? a.destination_username
                      : a.victim_username ??
                        (a.source_username === player.username
                          ? a.destination_username
                          : a.source_username);
                  return (
                    <tr key={a.transaction_id}>
                      <td data-area="name">{activityLabel(a.type)}</td>
                      <td data-area="meta" className="sub">
                        {counterpart ?? "—"}
                      </td>
                      <td data-area="value" className="right money">
                        {formatMoneyOrHidden(a.amount_masked ? null : a.amount)}
                      </td>
                      <td data-area="value" className="right sub">
                        {timeAgo(a.created_at)}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  );
}
