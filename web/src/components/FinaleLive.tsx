"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { finaleLiveSchema, type FinaleLive } from "@/lib/schema";
import { teamColor } from "@/lib/format";

const EGG_COUNT = 5;

const PHASE_LABEL: Record<string, string> = {
  STAGE_ONE: "Stage 1 · Capture",
  INTERMISSION_ONE: "Intermission",
  STAGE_TWO: "Stage 2 · Capture",
  INTERMISSION_TWO: "Intermission",
  EGG_ESCAPE: "Egg Escape",
  ENDED: "Finale complete",
  IDLE: "Standing by",
};

function phaseLabel(phase: string): string {
  return PHASE_LABEL[phase] ?? phase;
}

function countdown(deadline: Date | string | null, now: number): string | null {
  if (!deadline) return null;
  const ms = deadline instanceof Date ? deadline.getTime() : new Date(deadline).getTime();
  if (Number.isNaN(ms)) return null;
  const secs = Math.max(0, Math.round((ms - now) / 1000));
  const m = Math.floor(secs / 60);
  const s = secs % 60;
  return `${m}:${s.toString().padStart(2, "0")}`;
}

interface Props {
  initial: FinaleLive | null;
  pollMs?: number;
}

/**
 * Live finale dashboard: polls `/api/finale` while the tab is visible and ticks a local clock each
 * second so the countdowns stay smooth between polls. Shows an idle state when no finale is running.
 */
export function FinaleLive({ initial, pollMs = 3000 }: Props) {
  const [finale, setFinale] = useState<FinaleLive | null>(initial);
  const [stale, setStale] = useState(false);
  const [now, setNow] = useState<number>(() => Date.now());
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);

  const poll = useCallback(async () => {
    try {
      const res = await fetch("/api/finale", { cache: "no-store" });
      if (!res.ok) throw new Error(`status ${res.status}`);
      const data = (await res.json()) as { finale: unknown };
      // Re-validate at the client boundary: JSON revives timestamps as strings, so coerce them
      // back to Date (and tolerate an unknown enum) via the same schema the server uses.
      if (data.finale == null) {
        setFinale(null);
      } else {
        const parsed = finaleLiveSchema.safeParse(data.finale);
        if (parsed.success) {
          setFinale(parsed.data);
        }
      }
      setStale(false);
    } catch {
      setStale(true);
    }
  }, []);

  useEffect(() => {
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
  }, [poll, pollMs]);

  // Local 1s clock for smooth countdowns.
  useEffect(() => {
    const id = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(id);
  }, []);

  if (!finale) {
    return (
      <div className="finale-idle">
        <div className="live-row">
          <span className={`live-dot${stale ? " stale" : ""}`} aria-hidden="true" />
          {stale ? "Reconnecting…" : "No finale running"}
        </div>
        <h2>The Day 5 finale is not live right now.</h2>
        <p className="page-sub">
          When the finale begins, the stage, capture objectives and the five-egg escape appear here
          in real time.
        </p>
      </div>
    );
  }

  const isCapture = finale.phase === "STAGE_ONE" || finale.phase === "STAGE_TWO";
  const isIntermission =
    finale.phase === "INTERMISSION_ONE" || finale.phase === "INTERMISSION_TWO";
  const isEgg = finale.phase === "EGG_ESCAPE";
  const intermissionLeft = countdown(finale.intermission_deadline, now);
  const eggLeft = countdown(finale.egg_carry_deadline, now);

  return (
    <div className="finale-live">
      <div className="live-row">
        <span className={`live-dot${stale ? " stale" : ""}`} aria-hidden="true" />
        {stale ? "Reconnecting… showing last update" : "Live · updates every few seconds"}
      </div>

      <div className="finale-phase">
        <div className="eyebrow">Day 5 finale</div>
        <h2>
          {phaseLabel(finale.phase)}
          {finale.paused && <span className="finale-paused"> paused</span>}
        </h2>
        {isIntermission && intermissionLeft && (
          <div className="finale-countdown" aria-label="Intermission time remaining">
            {intermissionLeft}
          </div>
        )}
      </div>

      {isCapture && finale.capture_point != null && (
        <div className="finale-card">
          <div className="finale-card-head">
            <h3>Capture point {finale.capture_point} of 3</h3>
            {finale.capture_team_name && (
              <span className="team-chip">
                <span
                  className="team-dot"
                  style={{ background: teamColor(finale.capture_team_color) }}
                  aria-hidden="true"
                />
                {finale.capture_team_name}
              </span>
            )}
          </div>
          <div
            className="finale-bar"
            role="progressbar"
            aria-valuenow={finale.capture_percent ?? 0}
            aria-valuemin={0}
            aria-valuemax={100}
          >
            <div
              className="finale-bar-fill"
              style={{
                width: `${Math.max(0, Math.min(100, finale.capture_percent ?? 0))}%`,
                background: teamColor(finale.capture_team_color),
              }}
            />
          </div>
          <div className="finale-bar-label">{finale.capture_percent ?? 0}% captured</div>
        </div>
      )}

      {isEgg && (
        <div className="finale-card">
          <div className="finale-card-head">
            <h3>Egg escape</h3>
            <span className="sub">{finale.egg_delivered_count} of {EGG_COUNT} delivered</span>
          </div>
          <div className="finale-dots" aria-label={`${finale.egg_delivered_count} of ${EGG_COUNT} eggs delivered`}>
            {Array.from({ length: EGG_COUNT }).map((_, i) => (
              <span
                key={i}
                className={`finale-dot${i < finale.egg_delivered_count ? " done" : ""}`}
                aria-hidden="true"
              />
            ))}
          </div>
          {finale.egg_state === "CARRIED" && finale.egg_carrier_username ? (
            <div className="finale-carrier">
              <strong>{finale.egg_carrier_username}</strong> is carrying egg {finale.egg_index}
              {eggLeft && <span className="finale-countdown small"> · {eggLeft}</span>}
            </div>
          ) : (
            <div className="finale-carrier sub">
              Egg {finale.egg_index ?? finale.egg_delivered_count + 1} is waiting at its spawn.
            </div>
          )}
        </div>
      )}

      {finale.spectator_usernames.length > 0 && (
        <div className="finale-card">
          <div className="finale-card-head">
            <h3>Delivered — now spectating</h3>
          </div>
          <div className="finale-spectators">
            {finale.spectator_usernames.map((name) => (
              <span key={name} className="finale-spectator">
                {name}
              </span>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
