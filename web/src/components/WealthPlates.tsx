"use client";

import Link from "next/link";
import type { TeamStanding } from "@/lib/schema";
import { formatMoney, standingLine, teamHref, teamInk } from "@/lib/format";
import { SeriesMark } from "./SeriesMark";
import { StaleNote, usePoll } from "./usePoll";

const SERIES = ["A", "B", "C", "D", "E", "F"];
const rowsOf = (j: unknown) => (j && Array.isArray((j as { rows?: unknown }).rows) ? ((j as { rows: TeamStanding[] }).rows) : undefined);

/** Team wealth as banknote plates; the leader's plate is wider with foil numerals. */
export function WealthPlates({ initial }: { initial: TeamStanding[] }) {
  const { data: teams, stale } = usePoll("/api/standings/teams", initial, rowsOf);
  const hidden = teams.every((t) => t.wealth == null);
  const total = teams.reduce((s, t) => s + (t.wealth ?? 0), 0);
  return (
    <>
      <StaleNote stale={stale} />
      <div className={`plates${teams.length === 2 ? " plates--n2" : ""}`}>
        {teams.map((t, i) => {
          const ink = teamInk(t.team_color);
          const lead = !hidden && t.rank === 1;
          const share = total && t.wealth != null ? t.wealth / total : 0;
          return (
            <Link key={t.team_id} href={teamHref(t.team_slug, t.team_id)} className={`plate${lead ? " plate--lead" : ""}`}>
              <span className="plate__mark"><SeriesMark seed={t.team_slug} color={ink} size={i === 0 ? 240 : 170} /></span>
              <span className="plate__series">Series {SERIES[i] ?? i + 1}{t.rank ? ` · No. ${t.rank}` : ""}</span>
              <span className="plate__name" style={{ color: ink }}>{t.team_name}</span>
              {t.wealth == null ? (
                <span className="plate__hidden">Team totals are hidden right now</span>
              ) : (
                <>
                  <span className="plate__value">{formatMoney(t.wealth)}</span>
                  <span className="plate__meta">
                    {standingLine({ rank: t.rank, wealth: t.wealth, runnerUp: teams[1]?.wealth ?? null, gapToLeader: t.gap_to_leader, tiedAtTop: teams.filter((x) => x.rank === 1).length > 1 })}
                    {total ? ` · ${Math.round(share * 100)}% of all money` : ""}
                  </span>
                </>
              )}
              {i === 0 && !hidden && total > 0 ? (
                <span className="plate__share" aria-hidden="true">
                  {teams.map((x) => <span key={x.team_id} style={{ flex: Math.max(x.wealth ?? 0, 0), background: teamInk(x.team_color) }} />)}
                </span>
              ) : null}
            </Link>
          );
        })}
      </div>
    </>
  );
}
