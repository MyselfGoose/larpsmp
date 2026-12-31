import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { getEventHeartbeat } from "../runtime";
import { appQuery } from "@/lib/db-app";
import Link from "next/link";
import { EventCommandForm } from "../EventCommandForm";

export const metadata: Metadata = {
  title: "Finale — Ops",
};

export default async function FinaleOpsPage() {
  await requireCapability("admin");
  const hb = await getEventHeartbeat();
  const finale = hb.runtime.finale as Record<string, unknown> | undefined;

  const live = await appQuery<{
    session_id: string;
    phase: string;
    stage_number: string | null;
    capture_percent: string | null;
    team_name: string | null;
    team_color_hex: string | null;
    team_points: string | null;
  }>(
    `SELECT session_id, phase, stage_number, capture_percent,
            team_name, team_color_hex, team_points
     FROM public_finale_live
     ORDER BY team_points DESC NULLS LAST`,
  );

  return (
    <div className="ops-page">
      <h1>Finale Operations</h1>
      <p className="me-subtitle">
        <Link href="/ops/events">&larr; Events</Link>
        {hb.stale && " — Server offline or stale"}
      </p>

      <section className="ops-section">
        <h2>Live State</h2>
        {!finale ? (
          <p className="me-empty">No Finale runtime data available.</p>
        ) : (
          <div className="me-profile-card">
            <div className="me-profile-row">
              <span className="me-label">Phase</span>
              <span>{(finale.phase as string) ?? "Idle"}</span>
            </div>
            {finale.stage != null && (
              <div className="me-profile-row">
                <span className="me-label">Stage</span>
                <span>{String(finale.stage)}</span>
              </div>
            )}
            {finale.eggCarrier != null && (
              <div className="me-profile-row">
                <span className="me-label">Egg carrier</span>
                <span>{String(finale.eggCarrier)}</span>
              </div>
            )}
            {finale.eggsCollected != null && (
              <div className="me-profile-row">
                <span className="me-label">Eggs collected</span>
                <span>{String(finale.eggsCollected)}</span>
              </div>
            )}
          </div>
        )}
      </section>

      <section className="ops-section">
        <h2>Controls</h2>
        <EventCommandForm
          actions={[
            { type: "finale.start", label: "Start finale" },
            { type: "finale.pause", label: "Pause finale" },
            { type: "finale.resume", label: "Resume finale" },
            { type: "finale.skip_stage", label: "Skip stage" },
            { type: "finale.egg.return", label: "Return egg" },
            { type: "finale.egg.skip", label: "Skip egg" },
            { type: "finale.stop", label: "Stop finale" },
          ]}
        />
      </section>

      <section className="ops-section">
        <h2>Finale Live Data</h2>
        {live.length === 0 ? (
          <p className="me-empty">No finale live data.</p>
        ) : (
          <table className="ops-table">
            <thead>
              <tr>
                <th>Team</th>
                <th>Phase</th>
                <th>Stage</th>
                <th className="ops-table__right">Points</th>
                <th className="ops-table__right">Capture %</th>
              </tr>
            </thead>
            <tbody>
              {live.map((r, i) => (
                <tr key={i}>
                  <td>
                    {r.team_name ? (
                      <span style={r.team_color_hex ? { color: r.team_color_hex } : undefined}>
                        {r.team_name}
                      </span>
                    ) : (
                      "—"
                    )}
                  </td>
                  <td>{r.phase}</td>
                  <td>{r.stage_number ?? "—"}</td>
                  <td className="ops-table__right">{r.team_points ?? "—"}</td>
                  <td className="ops-table__right">
                    {r.capture_percent ? `${parseFloat(r.capture_percent).toFixed(1)}%` : "—"}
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
