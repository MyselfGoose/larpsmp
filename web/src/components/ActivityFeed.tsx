"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import type { PublicActivityItem } from "@/lib/activity";
import { activityLabel, formatDateTime, formatMoneyOrHidden, playerHref, timeAgo } from "@/lib/format";

interface Props {
  initialRows: PublicActivityItem[];
  offset: number;
  limit: number;
  hasMore: boolean;
  pollMs?: number;
}

/**
 * Paginated public activity feed. The first page (offset 0) polls ~every 5s while visible and
 * keeps the last good snapshot on failure; deeper pages are static with prev/next links.
 */
export function ActivityFeed({ initialRows, offset, limit, hasMore, pollMs = 5000 }: Props) {
  const [rows, setRows] = useState<PublicActivityItem[]>(initialRows);
  const [stale, setStale] = useState(false);
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const live = offset === 0;

  const poll = useCallback(async () => {
    try {
      const res = await fetch(`/api/activity?offset=0&limit=${limit}`, { cache: "no-store" });
      if (!res.ok) throw new Error(`status ${res.status}`);
      const data = (await res.json()) as { rows: PublicActivityItem[] };
      if (Array.isArray(data.rows)) {
        setRows(data.rows);
        setStale(false);
      }
    } catch {
      setStale(true);
    }
  }, [limit]);

  useEffect(() => {
    if (!live) return;
    function schedule() {
      if (timer.current) clearTimeout(timer.current);
      timer.current = setTimeout(tick, pollMs);
    }
    async function tick() {
      if (document.visibilityState === "visible") await poll();
      schedule();
    }
    function onVisibility() {
      if (document.visibilityState === "visible") void poll();
    }
    schedule();
    document.addEventListener("visibilitychange", onVisibility);
    return () => {
      if (timer.current) clearTimeout(timer.current);
      document.removeEventListener("visibilitychange", onVisibility);
    };
  }, [live, poll, pollMs]);

  const prevOffset = Math.max(0, offset - limit);
  const nextOffset = offset + limit;

  return (
    <div>
      {live ? (
        <div className="live-row" style={{ marginBottom: 10 }}>
          <span className={`live-dot${stale ? " stale" : ""}`} aria-hidden="true" />
          {stale ? "Reconnecting… showing last update" : "Live · updates every few seconds"}
        </div>
      ) : null}

      {rows.length === 0 ? (
        <div className="notice">
          <h3>No activity on this page</h3>
        </div>
      ) : (
        <div className="board">
          <table className="standings">
            <thead>
              <tr>
                <th scope="col">Event</th>
                <th scope="col">From → To</th>
                <th scope="col" className="right">
                  Amount
                </th>
                <th scope="col" className="right">
                  When
                </th>
              </tr>
            </thead>
            <tbody>
              {rows.map((a) => (
                <tr key={a.id}>
                  <td data-area="name">{activityLabel(a.type)}</td>
                  <td data-area="meta" className="sub">
                    <Actor name={a.victim ?? a.source} /> <span aria-hidden="true">→</span>{" "}
                    <Actor name={a.destination} />
                  </td>
                  <td data-area="value" className="right money">
                    {formatMoneyOrHidden(a.amount)}
                  </td>
                  <td data-area="value" className="right sub" title={formatDateTime(new Date(a.at))}>
                    {timeAgo(new Date(a.at))}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <nav
        aria-label="Activity pages"
        style={{ display: "flex", gap: 10, justifyContent: "space-between", marginTop: 14 }}
      >
        {offset > 0 ? (
          <Link className="btn" href={`/activity?offset=${prevOffset}`}>
            ← Newer
          </Link>
        ) : (
          <span />
        )}
        {hasMore ? (
          <Link className="btn" href={`/activity?offset=${nextOffset}`}>
            Older →
          </Link>
        ) : (
          <span />
        )}
      </nav>
    </div>
  );
}

function Actor({ name }: { name: string | null }) {
  if (!name) return <span>system</span>;
  return (
    <Link href={playerHref(name)} className="name">
      {name}
    </Link>
  );
}
