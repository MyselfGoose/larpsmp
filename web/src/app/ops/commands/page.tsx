import type { Metadata } from "next";
import Link from "next/link";
import { cancelCommandAction } from "@/app/actions/commands";
import { OpsHead } from "@/components/ops/OpsHead";
import { commandLabel } from "@/lib/command-label";
import { requireCapability } from "@/lib/dal";
import { COMMAND_STATUSES, commandCounts, listCommands } from "@/lib/private/ops";
import { getOpsStatus } from "@/lib/private/ops";
import { competitionZone } from "@/lib/zone";
import { z } from "zod";

export const metadata: Metadata = { title: "Commands — Ops" };
export const dynamic = "force-dynamic";

const CHIP: Record<string, string> = { APPLIED: "chip--ok", PENDING: "chip--wait", PROCESSING: "chip--wait", REJECTED: "chip--error", FAILED: "chip--error", EXPIRED: "chip--warn", CANCELLED: "chip--neutral", OUTCOME_UNKNOWN: "chip--warn", APPLIED_UNSAVED: "chip--warn" };
const LABEL: Record<string, string> = { APPLIED: "Done", PENDING: "Queued", PROCESSING: "Running", REJECTED: "Rejected", FAILED: "Failed", EXPIRED: "Expired", CANCELLED: "Cancelled", OUTCOME_UNKNOWN: "Unknown outcome", APPLIED_UNSAVED: "Done, not saved" };
const NEEDS_ACTION: Record<string, string> = {
  OUTCOME_UNKNOWN: "The plugin may have acted before it stopped. Check the audit log and the thing it touched before sending it again.",
  APPLIED_UNSAVED: "It ran, but the result could not be saved (for example a freeze that did not persist). Check the competition state.",
  FAILED: "It started and hit an error. Read the detail; the change may be partly applied.",
  EXPIRED: "Nothing was changed: the server did not pick it up in time. Send it again if it is still needed.",
};

const filters = z.object({
  status: z.enum(COMMAND_STATUSES).optional().catch(undefined),
  type: z.string().regex(/^[a-z0-9_.]{1,40}$/).optional().catch(undefined),
  actor: z.string().regex(/^[A-Za-z0-9_]{1,16}$/).optional().catch(undefined),
  before: z.coerce.date().optional().catch(undefined),
});

export default async function CommandsPage({ searchParams }: { searchParams: Promise<Record<string, string | undefined>> }) {
  await requireCapability("admin");
  const f = filters.parse(await searchParams);
  const [rows, counts, zone, status] = await Promise.all([listCommands({ ...f, limit: 50 }), commandCounts(), competitionZone(), getOpsStatus()]);
  const when = (d: Date) => d.toLocaleString("en-GB", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit", second: "2-digit", timeZone: zone });
  const last = rows[rows.length - 1];
  const qs = (extra: Record<string, string>) => new URLSearchParams(Object.entries({ ...f, before: f.before?.toISOString(), ...extra }).filter((e): e is [string, string] => typeof e[1] === "string" && e[1] !== "")).toString();
  const tiles: { label: string; value: number; status?: string; warn: boolean }[] = [
    { label: "Queued", value: counts.pending, status: "PENDING", warn: counts.pending > 0 && !status.online },
    { label: "Running", value: counts.processing, status: "PROCESSING", warn: false },
    { label: "Failed (24 h)", value: counts.failed24h, status: "FAILED", warn: counts.failed24h > 0 },
    { label: "Expired (24 h)", value: counts.expired24h, status: "EXPIRED", warn: counts.expired24h > 0 },
    { label: "Needs a check", value: counts.unknown, status: "OUTCOME_UNKNOWN", warn: counts.unknown > 0 },
  ];
  return (
    <>
      <OpsHead title="Commands">
        Everything sent from the website to the game server, and what happened. A queued command can be cancelled until the server starts it; a running one cannot.
      </OpsHead>
      {!status.online ? <p className="callout callout--warn" style={{ marginBottom: 16 }}>The game server is not responding. Queued commands will expire if it does not come back in time.</p> : null}
      <dl className="stat-row" aria-label="Command queue">
        {tiles.map((t) => (
          <Link key={t.label} className={`stat${t.warn ? " stat--warn" : ""}`} href={t.status ? `/ops/commands?status=${t.status}` : "/ops/commands"}>
            <dt>{t.label}</dt><dd>{t.value}</dd>
          </Link>
        ))}
      </dl>
      {counts.oldestPendingSeconds != null && counts.oldestPendingSeconds > 30 ? (
        <p className="callout callout--warn" style={{ marginBottom: 16 }}>The oldest queued command has waited {counts.oldestPendingSeconds} s. The command processor may be stuck or the server offline.</p>
      ) : null}

      <form className="panel" method="get" style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(150px, 1fr))", gap: 12, alignItems: "end", marginBottom: 16 }}>
        <div className="field"><label htmlFor="status">State</label>
          <select id="status" name="status" defaultValue={f.status ?? ""}><option value="">Any</option>{COMMAND_STATUSES.map((s) => <option key={s} value={s}>{LABEL[s] ?? s}</option>)}</select></div>
        <div className="field"><label htmlFor="type">Command starts with</label><input id="type" name="type" defaultValue={f.type ?? ""} maxLength={40} placeholder="money" /></div>
        <div className="field"><label htmlFor="actor">Sent by</label><input id="actor" name="actor" defaultValue={f.actor ?? ""} maxLength={16} /></div>
        <div style={{ display: "flex", gap: 8 }}><button className="button button--primary" type="submit">Filter</button><Link className="button button--ghost" href="/ops/commands">Reset</Link></div>
      </form>

      <div className="table-wrap" tabIndex={0}>
        <table className="data-table">
          <thead><tr><th scope="col">Sent</th><th scope="col">Command</th><th scope="col">By</th><th scope="col">State</th><th scope="col">Outcome</th><th scope="col"><span className="sr-only">Actions</span></th></tr></thead>
          <tbody>
            {rows.length === 0 ? <tr><td className="empty" colSpan={6}>No commands match.</td></tr> : rows.map((r) => (
              <tr key={r.id}>
                <td className="num" style={{ textAlign: "left" }}>{when(r.submittedAt)}</td>
                <td>
                  <span title={r.type}>{commandLabel(r.type)}</span>
                  <details className="cmd-detail">
                    <summary>Details</summary>
                    <dl className="kv">
                      <div><dt>Id</dt><dd><code>{r.id}</code></dd></div>
                      <div><dt>Type</dt><dd><code>{r.type}</code> v{r.version}</dd></div>
                      <div><dt>Finished</dt><dd>{r.finishedAt ? `${when(r.finishedAt)} (${Math.max(0, Math.round((r.finishedAt.getTime() - r.submittedAt.getTime()) / 1000))} s)` : "Not yet"}</dd></div>
                      {r.reason ? <div><dt>Reason</dt><dd>{r.reason}</dd></div> : null}
                      <div><dt>Sent with</dt><dd><code>{JSON.stringify(r.payload)}</code></dd></div>
                      {r.result ? <div><dt>Result</dt><dd><code>{JSON.stringify(r.result).slice(0, 600)}</code></dd></div> : null}
                    </dl>
                  </details>
                </td>
                <td>{r.actor}</td>
                <td><span className={`chip ${CHIP[r.status] ?? "chip--neutral"}`}>{LABEL[r.status] ?? r.status}</span>{r.cancelRequested && r.status === "PENDING" ? <span className="row__sub">cancelling…</span> : null}</td>
                <td>
                  {r.errorDetail ?? r.errorCode ?? <span className="muted">—</span>}
                  {NEEDS_ACTION[r.status] ? <span className="row__sub">{NEEDS_ACTION[r.status]}</span> : null}
                </td>
                <td>
                  {r.status === "PENDING" && !r.cancelRequested ? (
                    <form action={cancelCommandAction}><input type="hidden" name="id" value={r.id} /><button className="button button--ghost" type="submit">Cancel</button></form>
                  ) : null}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {rows.length === 50 && last ? <p style={{ marginTop: 12 }}><Link className="button" href={`/ops/commands?${qs({ before: last.submittedAt.toISOString() })}`}>Older commands</Link></p> : null}
    </>
  );
}
