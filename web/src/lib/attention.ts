/** What needs an administrator's attention right now, derived from live state. Pure, so it is unit-tested. */

export interface AttentionInput {
  online: boolean;
  ageSeconds: number | null;
  processorState: string | null;
  tps: number | null;
  warnings: string[];
  moneyFrozen: boolean;
  queue: { pending: number; oldestPendingSeconds: number | null; failed24h: number; expired24h: number; unknown: number };
  roster: { competitors: number; withoutTeam: number; withoutTier: number; unverifiedEmail: number; withoutRole: number; teamsWithoutCaptain: number; operators: number };
  competition: { finalCutoffAt: Date | null; frozenAt: Date | null; resultsPublishedAt: Date | null };
  now: Date;
}

export interface AttentionItem { level: "danger" | "warn" | "info"; text: string; href?: string }

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

export function buildAttention(i: AttentionInput): AttentionItem[] {
  const items: AttentionItem[] = [];
  if (!i.online) {
    items.push({ level: "danger", text: i.ageSeconds == null ? "The game server has never reported in. Nothing you send from here will run." : `The game server stopped responding ${i.ageSeconds}s ago. Commands are refused until it is back.`, href: "/ops/commands" });
  } else {
    if (i.processorState !== "running") items.push({ level: "danger", text: `The command processor is “${i.processorState ?? "unknown"}”, not running. Commands will queue but not run.`, href: "/ops/commands" });
    if (i.tps != null && i.tps < 15) items.push({ level: "warn", text: `The server is lagging (${i.tps.toFixed(1)} TPS).` });
  }
  for (const w of i.warnings.slice(0, 3)) items.push({ level: "warn", text: `Server warning: ${w}` });

  const q = i.queue;
  if (q.unknown > 0) items.push({ level: "danger", text: `${plural(q.unknown, "command")} with an unknown outcome. Check what they touched before repeating them.`, href: "/ops/commands?status=OUTCOME_UNKNOWN" });
  if (q.oldestPendingSeconds != null && q.oldestPendingSeconds > 30) items.push({ level: "warn", text: `A command has been queued for ${q.oldestPendingSeconds}s.`, href: "/ops/commands?status=PENDING" });
  if (q.failed24h > 0) items.push({ level: "warn", text: `${plural(q.failed24h, "command")} failed in the last 24 hours.`, href: "/ops/commands?status=FAILED" });
  if (q.expired24h > 0) items.push({ level: "info", text: `${plural(q.expired24h, "command")} expired unrun in the last 24 hours.`, href: "/ops/commands?status=EXPIRED" });

  const r = i.roster;
  if (r.operators === 0) items.push({ level: "warn", text: "No server operator exists. Policy and bank-closing need one: run /larp serverop <account> in the server console.", href: "/ops/admins" });
  if (r.withoutRole > 0) items.push({ level: "info", text: `${plural(r.withoutRole, "account")} with no role yet (neither competitor nor spectator).`, href: "/ops/accounts" });
  if (r.withoutTeam > 0) items.push({ level: "warn", text: `${plural(r.withoutTeam, "competitor")} without a team.`, href: "/ops/accounts" });
  if (r.withoutTier > 0) items.push({ level: "warn", text: `${plural(r.withoutTier, "competitor")} without a tier (kill rewards depend on it).`, href: "/ops/accounts" });
  if (r.teamsWithoutCaptain > 0) items.push({ level: "warn", text: `${plural(r.teamsWithoutCaptain, "team")} without a captain (needed to choose an auction bidder).`, href: "/ops/teams" });
  if (r.unverifiedEmail > 0) items.push({ level: "info", text: `${plural(r.unverifiedEmail, "competitor")} with an unverified email.`, href: "/ops/accounts" });

  const c = i.competition;
  if (c.frozenAt && !c.resultsPublishedAt) items.push({ level: "warn", text: "The bank is closed but the results are not published yet.", href: "/ops/schedule" });
  else if (i.moneyFrozen && !c.frozenAt) items.push({ level: "warn", text: "Money is frozen on the server but the competition is not closed.", href: "/ops/schedule" });
  if (c.finalCutoffAt && !c.frozenAt) {
    const hours = (c.finalCutoffAt.getTime() - i.now.getTime()) / 3_600_000;
    if (hours < 0) items.push({ level: "danger", text: "The final cutoff has passed but the bank has not closed.", href: "/ops/schedule" });
    else if (hours < 24) items.push({ level: "info", text: `The final cutoff is in ${hours < 1 ? "under an hour" : `${Math.round(hours)} hours`}.`, href: "/ops/schedule" });
  }
  const rank = { danger: 0, warn: 1, info: 2 } as const;
  return items.sort((a, b) => rank[a.level] - rank[b.level]);
}
