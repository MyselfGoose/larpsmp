import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { getEventHeartbeat } from "../runtime";
import { appQuery } from "@/lib/db-app";
import Link from "next/link";
import { EventCommandForm } from "../EventCommandForm";

export const metadata: Metadata = {
  title: "Capture — Ops",
};

export default async function CaptureOpsPage() {
  await requireCapability("admin");
  const hb = await getEventHeartbeat();
  const capture = hb.runtime.capture as Record<string, unknown> | undefined;

  const history = await appQuery<{
    id: string;
    team_name: string;
    team_color_hex: string | null;
    point_name: string | null;
    day_key: string;
    capture_time_ms: string | null;
    payout: string | null;
    created_at: string;
  }>(
    `SELECT ch.capture_id AS id, ch.winning_team_name AS team_name, ch.winning_team_color AS team_color_hex,
            ch.point_id AS point_name, ch.day_key, NULL::bigint AS capture_time_ms, NULL::numeric AS payout, ch.completed_at AS created_at
     FROM public_capture_history ch
     ORDER BY ch.completed_at DESC
     LIMIT 50`,
  );

  return (
    <div className="ops-page">
      <h1>Capture Operations</h1>
      <p className="me-subtitle">
        <Link href="/ops/events">&larr; Events</Link>
        {hb.stale && " — Server offline or stale"}
      </p>

      <section className="ops-section">
        <h2>Live State</h2>
        {!capture ? (
          <p className="me-empty">No capture runtime data available.</p>
        ) : (
          <div className="me-profile-card">
            <div className="me-profile-row">
              <span className="me-label">Phase</span>
              <span>{(capture.phase as string) ?? "Idle"}</span>
            </div>
            {capture.activePoint != null && (
              <div className="me-profile-row">
                <span className="me-label">Active point</span>
                <span>{String(capture.activePoint)}</span>
              </div>
            )}
            {capture.pointValue != null && (
              <div className="me-profile-row">
                <span className="me-label">Point value</span>
                <span>${String(capture.pointValue)}</span>
              </div>
            )}
            {capture.occupancy != null && (
              <div className="me-profile-row">
                <span className="me-label">Occupancy</span>
                <span>{JSON.stringify(capture.occupancy)}</span>
              </div>
            )}
          </div>
        )}
      </section>

      <section className="ops-section">
        <h2>Controls</h2>
        <EventCommandForm
          actions={[
            { type: "capture.start", label: "Start capture" },
            { type: "capture.pause", label: "Pause capture" },
            { type: "capture.resume", label: "Resume capture" },
            { type: "capture.stop", label: "Stop capture" },
          ]}
        />
      </section>

      <section className="ops-section">
        <h2>Recent Captures ({history.length})</h2>
        {history.length === 0 ? (
          <p className="me-empty">No captures recorded yet.</p>
        ) : (
          <table className="ops-table">
            <thead>
              <tr>
                <th>Time</th>
                <th>Team</th>
                <th>Point</th>
                <th>Day</th>
                <th className="ops-table__right">Payout</th>
              </tr>
            </thead>
            <tbody>
              {history.map((h) => (
                <tr key={h.id}>
                  <td>{new Date(h.created_at).toLocaleString()}</td>
                  <td>
                    <span style={h.team_color_hex ? { color: h.team_color_hex } : undefined}>
                      {h.team_name}
                    </span>
                  </td>
                  <td>{h.point_name ?? "—"}</td>
                  <td>{h.day_key}</td>
                  <td className="ops-table__right">
                    {h.payout ? `$${parseInt(h.payout, 10).toLocaleString()}` : "—"}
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
