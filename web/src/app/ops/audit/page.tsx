import type { Metadata } from "next";
import Link from "next/link";
import { OpsHead } from "@/components/ops/OpsHead";
import { requireCapability } from "@/lib/dal";
import { listAudit } from "@/lib/private/ops";
import { competitionZone } from "@/lib/zone";
import { z } from "zod";

export const metadata: Metadata = { title: "Audit log — Ops" };
export const dynamic = "force-dynamic";

const filters = z.object({
  origin: z.enum(["GAME", "WEB", "CONSOLE", "SYSTEM"]).optional().catch(undefined),
  actor: z.string().regex(/^[A-Za-z0-9_]{1,16}$/).optional().catch(undefined),
  action: z.string().regex(/^[a-z0-9_.]{1,40}$/).optional().catch(undefined),
  before: z.coerce.date().optional().catch(undefined),
});

export default async function AuditOpsPage({ searchParams }: { searchParams: Promise<Record<string, string | undefined>> }) {
  await requireCapability("admin_elevated");
  const f = filters.parse(await searchParams);
  const [rows, zone] = await Promise.all([listAudit({ ...f, limit: 100 }), competitionZone()]);
  const last = rows[rows.length - 1];
  const qs = (extra: Record<string, string>) => new URLSearchParams(Object.entries({ ...f, before: f.before?.toISOString(), ...extra }).filter((e): e is [string, string] => typeof e[1] === "string" && e[1] !== "")).toString();
  return (
    <>
      <OpsHead title="Audit log">Every admin action, from the game, console and website. Web entries link to the command that caused them.</OpsHead>
      <form className="panel" method="get" style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(150px, 1fr))", gap: 12, alignItems: "end", marginBottom: 16 }}>
        <div className="field"><label htmlFor="origin">Origin</label>
          <select id="origin" name="origin" defaultValue={f.origin ?? ""}><option value="">Any</option>{["GAME", "WEB", "CONSOLE", "SYSTEM"].map((o) => <option key={o} value={o}>{o.toLowerCase()}</option>)}</select></div>
        <div className="field"><label htmlFor="actor">Actor</label><input id="actor" name="actor" defaultValue={f.actor ?? ""} maxLength={16} /></div>
        <div className="field"><label htmlFor="action">Action starts with</label><input id="action" name="action" defaultValue={f.action ?? ""} maxLength={40} placeholder="money" /></div>
        <div style={{ display: "flex", gap: 8 }}><button className="button button--primary" type="submit">Filter</button><Link className="button button--ghost" href="/ops/audit">Reset</Link></div>
      </form>
      <div className="table-wrap" tabIndex={0}>
        <table className="data-table">
          <thead><tr><th scope="col">When</th><th scope="col">Origin</th><th scope="col">Actor</th><th scope="col">Action</th><th scope="col">Target</th><th scope="col">Outcome</th><th scope="col">Reason</th></tr></thead>
          <tbody>
            {rows.length === 0 ? <tr><td className="empty" colSpan={7}>No entries match.</td></tr> : rows.map((r) => (
              <tr key={r.id}>
                <td className="num" style={{ textAlign: "left" }}>{r.occurredAt.toLocaleString("en-GB", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit", second: "2-digit", timeZone: zone })}</td>
                <td><span className="badge">{r.origin.toLowerCase()}</span></td>
                <td>{r.actor}</td>
                <td><code>{r.action}</code>{r.commandId ? <span className="row__sub" title={`Web command ${r.commandId}`} data-command-id={r.commandId}>command {r.commandId.slice(0, 8)}</span> : null}</td>
                <td>{r.targetKind ? `${r.targetKind} ${r.targetId ?? ""}` : <span className="muted">—</span>}</td>
                <td>{r.outcome ?? <span className="muted">—</span>}</td>
                <td>{r.reason ?? <span className="muted">—</span>}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {rows.length === 100 && last ? <p style={{ marginTop: 12 }}><Link className="button" href={`/ops/audit?${qs({ before: last.occurredAt.toISOString() })}`}>Older entries</Link></p> : null}
    </>
  );
}
