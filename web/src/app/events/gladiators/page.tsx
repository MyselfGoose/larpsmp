import Link from "next/link";
import { EmptyState, ErrorState, TeamChip } from "@/components/ui";
import { getGladiatorResults } from "@/lib/queries";
import { formatDateTime, humanizeToken } from "@/lib/format";
import type { GladiatorResult } from "@/lib/schema";

export const dynamic = "force-dynamic";
export const metadata = { title: "Gladiators" };

export default async function GladiatorsPage() {
  let rows: GladiatorResult[] | undefined;
  let failed = false;
  try {
    rows = await getGladiatorResults();
  } catch (error) {
    console.error("gladiators history failed:", error);
    failed = true;
  }

  const sessions = new Map<string, GladiatorResult[]>();
  for (const r of rows ?? []) {
    const list = sessions.get(r.session_id);
    if (list) list.push(r);
    else sessions.set(r.session_id, [r]);
  }

  return (
    <div className="container page">
      <div className="page-head"><div><div className="crumbs"><Link href="/events">Events</Link></div><h1 className="page-title">Gladiators</h1><p className="page-sub">Fight outcomes grouped by session.</p></div></div>
      {failed ? (
        <ErrorState title="Gladiators history unavailable" />
      ) : sessions.size > 0 ? (
        [...sessions.entries()].map(([sessionId, fights]) => {
          const when = fights.find((f) => f.started_at)?.started_at ?? null;
          return (
            <section key={sessionId} className="section" style={{ marginTop: 20 }}>
              <div className="section-head">
                <h2 style={{ fontSize: 18 }}>
                  Session
                  <span className="badge" style={{ marginLeft: 8 }}>
                    {fights.length} bout{fights.length === 1 ? "" : "s"}
                  </span>
                </h2>
                {when ? <span className="muted">{formatDateTime(when)}</span> : null}
              </div>
              <div className="table-wrap" tabIndex={0}>
                <table className="data-table">
                  <thead>
                    <tr>
                      <th scope="col">Bout</th>
                      <th scope="col">Matchup</th>
                      <th scope="col">Winner</th>
                      <th scope="col" className="num">
                        Status
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {fights.map((f) => (
                      <tr key={f.fight_id}>
                        <td data-area="rank">
                          <span className="rank">{f.bout_index}</span>
                        </td>
                        <td data-area="name">
                          <span style={{ display: "inline-flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
                            <TeamChip name={f.team_a_name} color={f.team_a_color} link={false} />
                            <span className="muted">vs</span>
                            <TeamChip name={f.team_b_name} color={f.team_b_color} link={false} />
                          </span>
                          <div className="muted">{humanizeToken(f.fight_kind)}</div>
                        </td>
                        <td data-area="meta">
                          {f.winning_team_name ? (
                            <TeamChip name={f.winning_team_name} color={f.winning_team_color} link={false} />
                          ) : (
                            <span className="muted">—</span>
                          )}
                        </td>
                        <td data-area="value" className="num">
                          <span className="badge">{humanizeToken(f.status)}</span>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          );
        })
      ) : (
        <EmptyState title="No Gladiators sessions yet">
          Fight outcomes appear here once a Gladiators event runs.
        </EmptyState>
      )}
    </div>
  );
}
