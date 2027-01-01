"use client";

import Link from "next/link";
import type { KillStanding, PlayerStanding, TeamStanding } from "@/lib/schema";
import { formatMoney, formatTier, playerHref, rowStanding, teamHref, teamInk } from "@/lib/format";
import { StaleNote, usePoll } from "./usePoll";

type Variant = "teams" | "players" | "kills";
type RowsFor<V extends Variant> = V extends "teams" ? TeamStanding[] : V extends "players" ? PlayerStanding[] : KillStanding[];

/** Ranked rows that refresh from `endpoint` every ~5 s while visible (keeps last good data). */
export function LiveLeaderboard<V extends Variant>({ variant, endpoint, initialRows, highlight }: { variant: V; endpoint: string; initialRows: RowsFor<V>; highlight?: string }) {
  const { data: rows, stale } = usePoll<RowsFor<V>>(endpoint, initialRows, (j) => {
    const r = (j as { rows?: unknown })?.rows;
    return Array.isArray(r) ? (r as RowsFor<V>) : undefined;
  });
  return (
    <>
      <StaleNote stale={stale} />
      <ol className="rows">
        {variant === "teams" && (rows as TeamStanding[]).map((t) => (
          <li key={t.team_id}>
            <Link className="row row--link" href={teamHref(t.team_slug, t.team_id)}>
              <span className="row__rank">{t.rank ?? "–"}</span>
              <span className="row__who"><span className="swatch" style={{ background: teamInk(t.team_color) }} aria-hidden="true" /><span>{t.team_name}<span className="row__sub">{t.wealth == null ? "Totals hidden" : rowStanding(t.gap_to_leader, (rows as TeamStanding[]).filter((x) => x.rank === 1).length > 1)}</span></span></span>
              <span className="row__value">{t.wealth == null ? <span className="muted">Hidden</span> : <span className="money">{formatMoney(t.wealth)}</span>}</span>
            </Link>
          </li>
        ))}
        {variant === "players" && (rows as PlayerStanding[]).map((p) => (
          <li key={p.account_id}>
            <Link className={`row row--link${highlight === p.username ? " row--me" : ""}`} href={playerHref(p.username)}>
              <span className="row__rank">{p.rank}</span>
              <span className="row__who"><span className="swatch" style={{ background: teamInk(p.team_color) }} aria-hidden="true" /><span>{p.username}<span className="row__sub">{p.team_name ?? "No team"} · {formatTier(p.tier)}</span></span></span>
              <span className="row__value money">{formatMoney(p.balance)}</span>
            </Link>
          </li>
        ))}
        {variant === "kills" && (rows as KillStanding[]).map((k) => (
          <li key={k.account_id}>
            <Link className="row row--link" href={playerHref(k.username)}>
              <span className="row__rank">{k.rank}</span>
              <span className="row__who"><span className="swatch" style={{ background: teamInk(k.team_color) }} aria-hidden="true" /><span>{k.username}<span className="row__sub">{k.team_name ?? "No team"}</span></span></span>
              <span className="row__value num">{k.kills} {k.kills === 1 ? "kill" : "kills"}</span>
            </Link>
          </li>
        ))}
      </ol>
    </>
  );
}
