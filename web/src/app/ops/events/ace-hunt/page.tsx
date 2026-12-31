import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { getEventHeartbeat } from "../runtime";
import { appQuery } from "@/lib/db-app";
import Link from "next/link";
import { EventCommandForm } from "../EventCommandForm";

export const metadata: Metadata = {
  title: "Ace Hunt — Ops",
};

export default async function AceHuntOpsPage() {
  await requireCapability("admin");
  const hb = await getEventHeartbeat();
  const aceHunt = hb.runtime.aceHunt as Record<string, unknown> | undefined;

  const results = await appQuery<{
    id: string;
    session_id: string;
    ace_username: string | null;
    ace_team_name: string | null;
    killer_username: string | null;
    killer_team_name: string | null;
    survived: boolean;
    created_at: string;
  }>(
    `SELECT id, session_id, ace_username, ace_team_name,
            killer_username, killer_team_name, survived, created_at
     FROM public_ace_hunt_results
     ORDER BY created_at DESC
     LIMIT 50`,
  );

  return (
    <div className="ops-page">
      <h1>Ace Hunt Operations</h1>
      <p className="me-subtitle">
        <Link href="/ops/events">&larr; Events</Link>
        {hb.stale && " — Server offline or stale"}
      </p>

      <section className="ops-section">
        <h2>Live State</h2>
        {!aceHunt ? (
          <p className="me-empty">No Ace Hunt runtime data available.</p>
        ) : (
          <div className="me-profile-card">
            <div className="me-profile-row">
              <span className="me-label">Phase</span>
              <span>{(aceHunt.phase as string) ?? "Idle"}</span>
            </div>
            {aceHunt.acesAlive != null && (
              <div className="me-profile-row">
                <span className="me-label">Aces alive</span>
                <span>{String(aceHunt.acesAlive)} / 3</span>
              </div>
            )}
          </div>
        )}
      </section>

      <section className="ops-section">
        <h2>Controls</h2>
        <EventCommandForm
          actions={[
            { type: "acehunt.prep", label: "Prep (assign aces)" },
            { type: "acehunt.begin", label: "Begin hunt" },
            { type: "acehunt.stop", label: "Stop hunt" },
            { type: "acehunt.cycle", label: "Cycle (new round)" },
          ]}
        />
      </section>

      <section className="ops-section">
        <h2>Results ({results.length})</h2>
        {results.length === 0 ? (
          <p className="me-empty">No Ace Hunt results yet.</p>
        ) : (
          <table className="ops-table">
            <thead>
              <tr>
                <th>Time</th>
                <th>Ace</th>
                <th>Team</th>
                <th>Outcome</th>
                <th>Killer</th>
              </tr>
            </thead>
            <tbody>
              {results.map((r) => (
                <tr key={r.id}>
                  <td>{new Date(r.created_at).toLocaleString()}</td>
                  <td>{r.ace_username ?? "—"}</td>
                  <td>{r.ace_team_name ?? "—"}</td>
                  <td>{r.survived ? "Survived" : "Eliminated"}</td>
                  <td>{r.killer_username ?? "—"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </div>
  );
}
