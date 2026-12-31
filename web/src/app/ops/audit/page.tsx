import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { appQuery } from "@/lib/db-app";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Audit Log — Ops",
};

export default async function AuditOpsPage() {
  await requireCapability("admin_elevated");

  const rows = await appQuery<{
    id: string;
    occurred_at: string;
    origin: string;
    actor_label: string | null;
    action: string;
    target_kind: string | null;
    target_id: string | null;
    reason: string | null;
    outcome: string | null;
  }>(
    `SELECT id, occurred_at, origin, actor_label, action,
            target_kind, target_id, reason, outcome
     FROM private_audit
     ORDER BY occurred_at DESC
     LIMIT 200`,
  );

  return (
    <div className="ops-page">
      <h1>Audit Log</h1>
      <p className="me-subtitle">
        <Link href="/ops">&larr; Ops</Link> &middot; Showing last 200 entries
      </p>

      {rows.length === 0 ? (
        <p className="me-empty">No audit entries yet.</p>
      ) : (
        <table className="ops-table">
          <thead>
            <tr>
              <th>Time</th>
              <th>Origin</th>
              <th>Actor</th>
              <th>Action</th>
              <th>Target</th>
              <th>Outcome</th>
              <th>Reason</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.id}>
                <td>{new Date(r.occurred_at).toLocaleString()}</td>
                <td>{r.origin}</td>
                <td>{r.actor_label ?? "—"}</td>
                <td>{r.action}</td>
                <td>
                  {r.target_kind && r.target_id
                    ? `${r.target_kind}:${r.target_id.slice(0, 8)}`
                    : "—"}
                </td>
                <td>{r.outcome ?? "—"}</td>
                <td>{r.reason ?? "—"}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  );
}
