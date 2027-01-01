"use client";

import Link from "next/link";
import { activitySentence, activitySign, type PublicActivityItem } from "@/lib/activity";
import { formatClock, formatMoney, playerHref } from "@/lib/format";
import { StaleNote, usePoll } from "./usePoll";

const dayOf = (iso: string, timeZone: string) => new Date(iso).toLocaleDateString("en-GB", { weekday: "long", day: "numeric", month: "long", timeZone });

/** The public ledger: day-grouped lines. Offset 0 is live; deeper pages are static. */
export function ActivityFeed({ initialRows, offset = 0, limit, hasMore = false, pager = true, groupDays = true, timeZone = "Europe/London" }: { initialRows: PublicActivityItem[]; offset?: number; limit: number; hasMore?: boolean; pager?: boolean; groupDays?: boolean; timeZone?: string }) {
  const { data: rows, stale } = usePoll(offset === 0 ? `/api/activity?offset=0&limit=${limit}` : null, initialRows, (j) => {
    const r = (j as { rows?: unknown })?.rows;
    return Array.isArray(r) ? (r as PublicActivityItem[]) : undefined;
  });
  return (
    <>
      <StaleNote stale={stale} />
      {rows.length === 0 ? (
        <div className="notice"><h3>Nothing on the ledger yet</h3><p>Kills, captures, auctions and payments appear here the moment the plugin records them.</p></div>
      ) : (
        <ul className="ledger">
          {rows.flatMap((a, i) => {
            const day = dayOf(a.at, timeZone);
            const out = [];
            if (groupDays && (i === 0 || dayOf(rows[i - 1]!.at, timeZone) !== day)) out.push(<li key={`d-${a.id}`} className="ledger__day">{day}</li>);
            const sign = activitySign(a.type);
            out.push(
              <li key={a.id}>
                <time dateTime={a.at}>{formatClock(new Date(a.at), timeZone)}</time>
                <span>{activitySentence(a).map((s, i) => typeof s === "string" ? <span key={i}>{s}</span> : <Link key={i} href={playerHref(s.player)}>{s.player}</Link>)}</span>
                <span className={`ledger__amt${sign < 0 ? " ledger__amt--out" : ""}`}>
                  {a.amount == null ? <span className="muted">Hidden</span> : `${sign < 0 ? "−" : sign > 0 ? "+" : ""}${formatMoney(a.amount)}`}
                </span>
              </li>,
            );
            return out;
          })}
        </ul>
      )}
      {pager && (offset > 0 || hasMore) ? (
        <nav aria-label="Ledger pages" style={{ display: "flex", justifyContent: "space-between", marginTop: 16 }}>
          {offset > 0 ? <Link className="button" href={`/activity?offset=${Math.max(0, offset - limit)}`}>Newer</Link> : <span />}
          {hasMore ? <Link className="button" href={`/activity?offset=${offset + limit}`}>Older</Link> : <span />}
        </nav>
      ) : null}
    </>
  );
}
