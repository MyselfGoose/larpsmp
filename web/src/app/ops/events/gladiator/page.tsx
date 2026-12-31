import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { getEventHeartbeat } from "../runtime";
import { appQuery } from "@/lib/db-app";
import Link from "next/link";
import { EventCommandForm } from "../EventCommandForm";

export const metadata: Metadata = {
  title: "Gladiators — Ops",
};

export default async function GladiatorOpsPage() {
  await requireCapability("admin");
  const hb = await getEventHeartbeat();
  const gladiator = hb.runtime.gladiator as Record<string, unknown> | undefined;

  const results = await appQuery<{
    id: string;
    session_id: string;
    placement: string;
    team_name: string | null;
    team_color_hex: string | null;
    player_username: string | null;
    payout: string | null;
    created_at: string;
  }>(
    `SELECT id, session_id, placement, team_name, team_color_hex,
            player_username, payout, created_at
     FROM public_gladiator_results
     ORDER BY created_at DESC
     LIMIT 50`,
  );

  return (
    <div className="ops-page">
      <h1>Gladiator Operations</h1>
      <p className="me-subtitle">
        <Link href="/ops/events">&larr; Events</Link>
        {hb.stale && " — Server offline or stale"}
      </p>

      <section className="ops-section">
        <h2>Live State</h2>
        {!gladiator ? (
          <p className="me-empty">No Gladiator runtime data available.</p>
        ) : (
          <div className="me-profile-card">
            <div className="me-profile-row">
              <span className="me-label">Phase</span>
              <span>{(gladiator.phase as string) ?? "Idle"}</span>
            </div>
            {gladiator.currentFight != null && (
              <div className="me-profile-row">
                <span className="me-label">Current fight</span>
                <span>{JSON.stringify(gladiator.currentFight)}</span>
              </div>
            )}
            {gladiator.boutsRemaining != null && (
              <div className="me-profile-row">
                <span className="me-label">Bouts remaining</span>
                <span>{String(gladiator.boutsRemaining)}</span>
              </div>
            )}
          </div>
        )}
      </section>

      <section className="ops-section">
        <h2>Controls</h2>
        <EventCommandForm
          actions={[
            { type: "gladiators.open", label: "Open session" },
            { type: "gladiators.fight.start", label: "Start fight" },
            { type: "gladiators.fight.skip", label: "Skip fight" },
            { type: "gladiators.fight.cancel", label: "Cancel fight" },
            { type: "gladiators.stop", label: "Stop session" },
            { type: "gladiators.payout", label: "Payout results" },
          ]}
        />
      </section>

      <section className="ops-section">
        <h2>Results ({results.length})</h2>
        {results.length === 0 ? (
          <p className="me-empty">No gladiator results yet.</p>
        ) : (
          <table className="ops-table">
            <thead>
              <tr>
                <th>Time</th>
                <th>Placement</th>
                <th>Player</th>
                <th>Team</th>
                <th className="ops-table__right">Payout</th>
              </tr>
            </thead>
            <tbody>
              {results.map((r) => (
                <tr key={r.id}>
                  <td>{new Date(r.created_at).toLocaleString()}</td>
                  <td>{r.placement}</td>
                  <td>{r.player_username ?? "—"}</td>
                  <td>
                    {r.team_name ? (
                      <span style={r.team_color_hex ? { color: r.team_color_hex } : undefined}>
                        {r.team_name}
                      </span>
                    ) : (
                      "—"
                    )}
                  </td>
                  <td className="ops-table__right">
                    {r.payout ? `$${parseInt(r.payout, 10).toLocaleString()}` : "—"}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </div>
  );
}
