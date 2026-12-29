"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import type { KillStanding, PlayerStanding, TeamStanding } from "@/lib/schema";
import { formatMoney, formatTier, playerHref, teamColor, teamHref } from "@/lib/format";

type Variant = "teams" | "players" | "kills";

type RowsFor<V extends Variant> = V extends "teams"
  ? TeamStanding[]
  : V extends "players"
    ? PlayerStanding[]
    : KillStanding[];

interface Props<V extends Variant> {
  variant: V;
  endpoint: string;
  initialRows: RowsFor<V>;
  pollMs?: number;
}

/**
 * Client leaderboard that renders server-provided rows and re-fetches `endpoint` about every
 * 5s while the tab is visible (Page Visibility API). On a failed poll it keeps the last good
 * data and shows a subtle "reconnecting" notice (WEB-F §C stale state).
 */
export function LiveLeaderboard<V extends Variant>({
  variant,
  endpoint,
  initialRows,
  pollMs = 5000,
}: Props<V>) {
  const [rows, setRows] = useState<RowsFor<V>>(initialRows);
  const [stale, setStale] = useState(false);
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);

  const poll = useCallback(async () => {
    try {
      const res = await fetch(endpoint, { cache: "no-store" });
      if (!res.ok) throw new Error(`status ${res.status}`);
      const data = (await res.json()) as { rows: RowsFor<V> };
      if (Array.isArray(data.rows)) {
        setRows(data.rows);
        setStale(false);
      }
    } catch {
      // Keep the last good snapshot; just flag the connection as stale.
      setStale(true);
    }
  }, [endpoint]);

  useEffect(() => {
    function schedule() {
      if (timer.current) clearTimeout(timer.current);
      timer.current = setTimeout(tick, pollMs);
    }
    async function tick() {
      if (document.visibilityState === "visible") {
        await poll();
      }
      schedule();
    }
    function onVisibility() {
      if (document.visibilityState === "visible") {
        void poll();
      }
    }
    schedule();
    document.addEventListener("visibilitychange", onVisibility);
    return () => {
      if (timer.current) clearTimeout(timer.current);
      document.removeEventListener("visibilitychange", onVisibility);
    };
  }, [poll, pollMs]);

  return (
    <div>
      <div className="live-row" style={{ marginBottom: 10 }}>
        <span className={`live-dot${stale ? " stale" : ""}`} aria-hidden="true" />
        {stale ? "Reconnecting… showing last update" : "Live · updates every few seconds"}
      </div>
      <div className="board">
        <table className="standings">
          <Header variant={variant} />
          <tbody>
            {variant === "teams" &&
              (rows as TeamStanding[]).map((t) => <TeamRow key={t.team_id} row={t} />)}
            {variant === "players" &&
              (rows as PlayerStanding[]).map((p) => <PlayerRow key={p.account_id} row={p} />)}
            {variant === "kills" &&
              (rows as KillStanding[]).map((k) => <KillRow key={k.account_id} row={k} />)}
          </tbody>
        </table>
      </div>
    </div>
  );
}

function Header({ variant }: { variant: Variant }) {
  return (
    <thead>
      <tr>
        <th scope="col" style={{ width: 70 }}>
          Rank
        </th>
        <th scope="col">{variant === "teams" ? "Team" : "Player"}</th>
        {variant !== "teams" && <th scope="col">Team</th>}
        <th scope="col" className="right">
          {variant === "teams" ? "Wealth" : variant === "players" ? "Balance" : "Kills"}
        </th>
      </tr>
    </thead>
  );
}

function RankCell({ rank }: { rank: number }) {
  const medal = rank === 1 ? "r1" : rank === 2 ? "r2" : rank === 3 ? "r3" : "";
  return (
    <td data-area="rank">
      <span className={`rank ${medal}`} aria-label={`Rank ${rank}`}>
        #{rank}
      </span>
    </td>
  );
}

function TeamRow({ row }: { row: TeamStanding }) {
  return (
    <tr>
      <RankCell rank={row.rank} />
      <td data-area="name">
        <Link href={teamHref(row.team_slug, row.team_id)}>
          <span className="team-chip">
            <span className="team-dot" style={{ background: teamColor(row.team_color) }} aria-hidden="true" />
            {row.team_name}
          </span>
        </Link>
      </td>
      <td data-area="value" className="right money">
        {formatMoney(row.wealth)}
      </td>
    </tr>
  );
}

function PlayerRow({ row }: { row: PlayerStanding }) {
  return (
    <tr>
      <RankCell rank={row.rank} />
      <td data-area="name">
        <Link href={playerHref(row.username)} className="name">
          {row.username}
        </Link>
        <div className="sub">{formatTier(row.tier)}</div>
      </td>
      <td data-area="meta">
        <TeamInline name={row.team_name} color={row.team_color} slug={row.team_slug} id={row.team_id} />
      </td>
      <td data-area="value" className="right money">
        {formatMoney(row.balance)}
      </td>
    </tr>
  );
}

function KillRow({ row }: { row: KillStanding }) {
  return (
    <tr>
      <RankCell rank={row.rank} />
      <td data-area="name">
        <Link href={playerHref(row.username)} className="name">
          {row.username}
        </Link>
      </td>
      <td data-area="meta">
        <TeamInline name={row.team_name} color={row.team_color} slug={row.team_slug} id={row.team_id} />
      </td>
      <td data-area="value" className="right num cell-strong">
        {row.kills}
      </td>
    </tr>
  );
}

function TeamInline({
  name,
  color,
  slug,
  id,
}: {
  name: string | null;
  color: string | null;
  slug: string | null;
  id: string | null;
}) {
  if (!name) return <span className="sub">No team</span>;
  const chip = (
    <span className="team-chip">
      <span className="team-dot" style={{ background: teamColor(color) }} aria-hidden="true" />
      {name}
    </span>
  );
  return id ? <Link href={teamHref(slug, id)}>{chip}</Link> : chip;
}
