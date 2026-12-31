import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { appQuery } from "@/lib/db-app";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Schedule — Ops",
};

export default async function ScheduleOpsPage() {
  await requireCapability("admin");

  const schedule = await appQuery<{
    id: string;
    kind: string;
    label: string;
    starts_at: string | null;
    ends_at: string | null;
    notes: string | null;
  }>(
    `SELECT id, kind, label, starts_at, ends_at, notes
     FROM competition_schedule
     ORDER BY starts_at NULLS LAST, label`,
  );

  const state = await appQuery<{
    timezone: string | null;
    final_cutoff_at: string | null;
    frozen_at: string | null;
    results_published_at: string | null;
  }>(
    `SELECT timezone, final_cutoff_at, frozen_at, results_published_at
     FROM competition_state
     LIMIT 1`,
  );

  const comp = state[0];

  return (
    <div className="ops-page">
      <h1>Competition Schedule</h1>
      <p className="me-subtitle">
        <Link href="/ops">&larr; Ops</Link>
      </p>

      <section className="ops-section">
        <h2>Competition State</h2>
        <div className="me-profile-card">
          <div className="me-profile-row">
            <span className="me-label">Timezone</span>
            <span>{comp?.timezone ?? "Not set"}</span>
          </div>
          <div className="me-profile-row">
            <span className="me-label">Final cutoff</span>
            <span>
              {comp?.final_cutoff_at
                ? new Date(comp.final_cutoff_at).toLocaleString()
                : "Not set"}
            </span>
          </div>
          <div className="me-profile-row">
            <span className="me-label">Frozen</span>
            <span>
              {comp?.frozen_at
                ? `Yes — ${new Date(comp.frozen_at).toLocaleString()}`
                : "No"}
            </span>
          </div>
          <div className="me-profile-row">
            <span className="me-label">Results published</span>
            <span>
              {comp?.results_published_at
                ? new Date(comp.results_published_at).toLocaleString()
                : "Not yet"}
            </span>
          </div>
        </div>
      </section>

      <section className="ops-section">
        <h2>Schedule ({schedule.length} entries)</h2>
        {schedule.length === 0 ? (
          <p className="me-empty">No schedule entries. Add them via the plugin or schedule editor.</p>
        ) : (
          <table className="ops-table">
            <thead>
              <tr>
                <th>Kind</th>
                <th>Label</th>
                <th>Starts</th>
                <th>Ends</th>
                <th>Notes</th>
              </tr>
            </thead>
            <tbody>
              {schedule.map((entry) => (
                <tr key={entry.id}>
                  <td>{entry.kind}</td>
                  <td>{entry.label}</td>
                  <td>
                    {entry.starts_at
                      ? new Date(entry.starts_at).toLocaleString()
                      : "TBA"}
                  </td>
                  <td>
                    {entry.ends_at
                      ? new Date(entry.ends_at).toLocaleString()
                      : "—"}
                  </td>
                  <td>{entry.notes ?? "—"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </div>
  );
}
