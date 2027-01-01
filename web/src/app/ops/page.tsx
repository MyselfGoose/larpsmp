import type { Metadata } from "next";
import Link from "next/link";
import { CommandLog } from "@/components/ops/CommandLog";
import { OpsHead } from "@/components/ops/OpsHead";
import { requireCapability } from "@/lib/dal";
import { formatMoney, formatWhen } from "@/lib/format";
import { competitionZone } from "@/lib/zone";
import { buildAttention } from "@/lib/attention";
import { commandCounts, getCompetitionState, getOpsStatus, getRosterReadiness, listSchedule, listTeams, recentCommands } from "@/lib/private/ops";

export const metadata: Metadata = { title: "Operations" };
export const dynamic = "force-dynamic";

const EVENTS = [
  ["capture", "Capture", "/ops/events/capture"], ["auction", "Auction", "/ops/events/auction"], ["acehunt", "Ace Hunt", "/ops/events/ace-hunt"],
  ["gladiators", "Gladiators", "/ops/events/gladiator"], ["finale", "Finale", "/ops/events/finale"],
] as const;

type Status = Awaited<ReturnType<typeof getOpsStatus>>;

/** Time-dependent summary, kept out of the component so rendering stays pure. */
function summarise(status: Status, comp: Awaited<ReturnType<typeof getCompetitionState>>, counts: Awaited<ReturnType<typeof commandCounts>>, roster: Awaited<ReturnType<typeof getRosterReadiness>>, schedule: Awaited<ReturnType<typeof listSchedule>>) {
  const now = new Date();
  const attention = buildAttention({
    online: status.online, ageSeconds: status.ageSeconds, processorState: status.processorState, tps: status.tps, warnings: status.warnings, moneyFrozen: status.moneyFrozen,
    queue: { pending: counts.pending, oldestPendingSeconds: counts.oldestPendingSeconds, failed24h: counts.failed24h, expired24h: counts.expired24h, unknown: counts.unknown },
    roster, competition: comp, now,
  });
  const upcoming = schedule.filter((r) => r.startsAt && r.startsAt.getTime() > now.getTime() - 2 * 3600_000).slice(0, 4);
  return { attention, upcoming };
}

export default async function OpsPage() {
  const session = await requireCapability("admin");
  const [status, comp, teams, commands, zone, counts, roster, schedule] = await Promise.all([getOpsStatus(), getCompetitionState(), listTeams(), recentCommands({ limit: 12 }), competitionZone(), commandCounts(), getRosterReadiness(), listSchedule()]);
  const { attention, upcoming } = summarise(status, comp, counts, roster, schedule);
  const tz = comp.timezone;
  return (
    <>
      <OpsHead title="Overview">Signed in as {session.username}{session.isOperator ? " (operator)" : ""}. Everything here is a request to the plugin; it checks permissions and game state again before acting.</OpsHead>
      <div className="grid grid--2" style={{ marginBottom: 16, alignItems: "start" }}>
        <section className="panel" aria-labelledby="attention-title">
          <div className="panel__title" id="attention-title">Needs attention <span className={`chip ${attention.length === 0 ? "chip--ok" : attention.some((a) => a.level === "danger") ? "chip--error" : "chip--warn"}`}>{attention.length === 0 ? "All clear" : attention.length}</span></div>
          {attention.length === 0 ? <p className="muted">Server healthy, no stuck or failed commands, roster complete.</p> : (
            <ul className="attention">
              {attention.map((a, idx) => (
                <li key={idx} className={`attention__item attention__item--${a.level}`}>
                  {a.href ? <Link href={a.href}>{a.text}</Link> : a.text}
                </li>
              ))}
            </ul>
          )}
        </section>
        <section className="panel" aria-labelledby="upcoming-title">
          <div className="panel__title" id="upcoming-title">Coming up <Link className="panel__meta" href="/ops/schedule">Edit schedule</Link></div>
          {upcoming.length === 0 ? <p className="muted">Nothing scheduled. Add the event days on the Schedule page.</p> : (
            <ul className="rows">
              {upcoming.map((r) => (
                <li key={r.id} className="row" style={{ gridTemplateColumns: "minmax(0,1fr) auto" }}>
                  <span>{r.label}<span className="row__sub">{r.kind}</span></span>
                  <span className="muted">{formatWhen(r.startsAt!, tz)}</span>
                </li>
              ))}
            </ul>
          )}
          <div className="quick-actions">
            <Link className="button" href="/ops/events/capture">Capture</Link>
            <Link className="button" href="/ops/economy">Economy</Link>
            <Link className="button" href="/ops/accounts">Accounts</Link>
            <Link className="button" href="/ops/commands">Commands</Link>
          </div>
        </section>
      </div>
      <div className="grid grid--3">
        {EVENTS.map(([key, label, href]) => {
          const e = status.pub[key] ?? {};
          const live = e.active === true;
          return (
            <Link key={key} href={href} className="panel" style={{ textDecoration: "none" }}>
              <div className="panel__title">{label} <span className={`chip ${live ? "chip--ok" : "chip--neutral"}`}>{live ? "Live" : "Idle"}</span></div>
              <p className="muted">{live ? (typeof e.phase === "string" ? e.phase.toLowerCase().replace(/_/g, " ") : typeof e.status === "string" ? e.status.toLowerCase() : "running") : status.online ? "Not running" : "Server offline"}</p>
            </Link>
          );
        })}
        <Link href="/ops/schedule" className="panel" style={{ textDecoration: "none" }}>
          <div className="panel__title">Competition <span className={`chip ${comp.resultsPublishedAt ? "chip--ok" : comp.frozenAt ? "chip--warn" : "chip--neutral"}`}>{comp.resultsPublishedAt ? "Results out" : comp.frozenAt ? "Bank closed" : "Running"}</span></div>
          <p className="muted">{comp.finalCutoffAt ? `Cutoff ${formatWhen(comp.finalCutoffAt, tz)}` : "No final cutoff set"}</p>
        </Link>
      </div>
      <div className="grid grid--2" style={{ marginTop: 16 }}>
        <section className="panel">
          <div className="panel__title">Team wealth <span className="panel__meta">true totals, ignoring visibility</span></div>
          <ul className="rows">
            {teams.map((t) => (
              <li key={t.id} className="row" style={{ gridTemplateColumns: "minmax(0,1fr) auto" }}>
                <span className="row__who"><span>{t.name}<span className="row__sub">{t.competitors} competitors · captain {t.captain ?? "none"}</span></span></span>
                <span className="money">{formatMoney(t.wealth)}</span>
              </li>
            ))}
          </ul>
        </section>
        <section className="panel">
          <div className="panel__title">Server</div>
          <dl className="kv">
            <div><dt>Heartbeat</dt><dd>{status.ageSeconds == null ? "Never" : `${status.ageSeconds}s ago`}</dd></div>
            <div><dt>Plugin</dt><dd>{status.pluginVersion ?? "—"}</dd></div>
            <div><dt>Processor</dt><dd>{status.processorState ?? "—"}</dd></div>
            <div><dt>Warnings</dt><dd>{status.warnings.length ? status.warnings.join("; ") : <span className="muted">None</span>}</dd></div>
          </dl>
        </section>
      </div>
      <section className="panel" style={{ marginTop: 16 }}>
        <div className="panel__title">Recent commands <Link className="panel__meta" href="/ops/audit">Audit log</Link></div>
        <CommandLog rows={commands} zone={zone} />
      </section>
    </>
  );
}
