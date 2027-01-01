import type { CommandRow } from "@/lib/private/ops";
import { commandLabel } from "@/lib/command-label";

const CHIP: Record<string, string> = { APPLIED: "chip--ok", PENDING: "chip--wait", PROCESSING: "chip--wait", REJECTED: "chip--error", FAILED: "chip--error", EXPIRED: "chip--warn", CANCELLED: "chip--neutral", OUTCOME_UNKNOWN: "chip--warn", APPLIED_UNSAVED: "chip--warn" };
const LABEL: Record<string, string> = { APPLIED: "Done", PENDING: "Queued", PROCESSING: "Running", REJECTED: "Rejected", FAILED: "Failed", EXPIRED: "Expired", CANCELLED: "Cancelled", OUTCOME_UNKNOWN: "Unknown outcome", APPLIED_UNSAVED: "Done, not saved" };
const t = (d: Date, timeZone: string) => d.toLocaleString("en-GB", { weekday: "short", day: "numeric", month: "short", hour: "2-digit", minute: "2-digit", second: "2-digit", timeZone });

/** Recent web commands with their final state. Never shows secrets (not selectable by web_app). */
export function CommandLog({ rows, zone, empty = "No commands sent from the website yet." }: { rows: CommandRow[]; zone: string; empty?: string }) {
  if (rows.length === 0) return <p className="muted">{empty}</p>;
  return (
    <div className="table-wrap" tabIndex={0}>
      <table className="data-table">
        <thead><tr><th scope="col">Sent</th><th scope="col">Command</th><th scope="col">By</th><th scope="col">State</th><th scope="col">Detail</th></tr></thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.id}>
              <td className="num" style={{ textAlign: "left" }}>{t(r.submittedAt, zone)}</td>
              <td><span title={r.type}>{commandLabel(r.type)}</span>{Object.keys(r.payload).length ? <span className="row__sub">{Object.entries(r.payload).map(([k, v]) => `${k}=${String(v)}`).join(" · ")}</span> : null}</td>
              <td>{r.actor}</td>
              <td><span className={`chip ${CHIP[r.status] ?? "chip--neutral"}`}>{LABEL[r.status] ?? r.status}</span></td>
              <td>{r.errorDetail ?? r.errorCode ?? r.reason ?? <span className="muted">—</span>}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
