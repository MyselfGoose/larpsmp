import Link from "next/link";
import { EmptyState, ErrorState, TeamChip } from "@/components/ui";
import { getAceHuntResults } from "@/lib/queries";
import { formatDateTime, humanizeToken } from "@/lib/format";
import type { AceHuntResult } from "@/lib/schema";

export const dynamic = "force-dynamic";
export const metadata = { title: "Ace Hunt" };

export default async function AceHuntPage() {
  let rows: AceHuntResult[] | undefined;
  let failed = false;
  try {
    rows = await getAceHuntResults();
  } catch (error) {
    console.error("ace hunt history failed:", error);
    failed = true;
  }

  // Group scored deaths into sessions (rows arrive newest-death first).
  const sessions = new Map<string, AceHuntResult[]>();
  for (const r of rows ?? []) {
    const list = sessions.get(r.session_id);
    if (list) list.push(r);
    else sessions.set(r.session_id, [r]);
  }

  return (
    <div className="container page">
      <div className="page-head"><div><div className="crumbs"><Link href="/events">Events</Link></div><h1 className="page-title">Ace Hunt</h1><p className="page-sub">Hunt sessions and the scored deaths within each.</p></div></div>
      {failed ? (
        <ErrorState title="Ace Hunt history unavailable" />
      ) : sessions.size > 0 ? (
        [...sessions.entries()].map(([sessionId, deaths]) => {
          const head = deaths[0];
          const when = head?.died_at;
          return (
            <section key={sessionId} className="section" style={{ marginTop: 20 }}>
              <div className="section-head">
                <h2 style={{ fontSize: 18 }}>
                  {head ? humanizeToken(head.session_phase) : "Session"}{" "}
                  <span className="badge" style={{ marginLeft: 8 }}>
                    {deaths.length} scored
                  </span>
                </h2>
                {when ? <span className="muted">{formatDateTime(when)}</span> : null}
              </div>
              <div className="table-wrap" tabIndex={0}>
                <table className="data-table">
                  <thead>
                    <tr>
                      <th scope="col">#</th>
                      <th scope="col">Ace eliminated</th>
                      <th scope="col">By</th>
                    </tr>
                  </thead>
                  <tbody>
                    {deaths.map((d) => (
                      <tr key={`${d.session_id}-${d.ace_account_id}-${d.died_at.toISOString()}`}>
                        <td data-area="rank">
                          <span className="rank">{d.death_order ?? "—"}</span>
                        </td>
                        <td data-area="name">
                          <span className="name">{d.ace_username ?? "Unknown"}</span>
                          <div className="muted">
                            <TeamChip name={d.ace_team_name} color={d.ace_team_color} link={false} />
                          </div>
                        </td>
                        <td data-area="meta">
                          {d.killer_username ? (
                            <>
                              <span className="name">{d.killer_username}</span>
                              <div className="muted">
                                <TeamChip
                                  name={d.killer_team_name}
                                  color={d.killer_team_color}
                                  link={false}
                                />
                              </div>
                            </>
                          ) : (
                            <span className="muted">—</span>
                          )}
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
        <EmptyState title="No Ace Hunt sessions yet">
          Scored deaths appear here once an Ace Hunt runs.
        </EmptyState>
      )}
    </div>
  );
}
