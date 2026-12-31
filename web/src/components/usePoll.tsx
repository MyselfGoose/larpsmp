"use client";

import { useEffect, useEffectEvent, useState } from "react";

/** Poll a JSON endpoint while the tab is visible; keeps the last good value and flags staleness. */
export function usePoll<T>(endpoint: string | null, initial: T, pick: (json: unknown) => T | undefined, ms = 5000) {
  const [data, setData] = useState<T>(initial);
  const [stale, setStale] = useState(false);
  const pickNext = useEffectEvent((json: unknown) => pick(json));
  useEffect(() => {
    if (!endpoint) return;
    let stop = false;
    async function tick() {
      if (document.visibilityState !== "visible") return;
      try {
        const res = await fetch(endpoint!, { cache: "no-store" });
        if (!res.ok) throw new Error(String(res.status));
        const next = pickNext(await res.json());
        if (!stop && next !== undefined) { setData(next); setStale(false); }
      } catch {
        if (!stop) setStale(true);
      }
    }
    const id = setInterval(tick, ms);
    document.addEventListener("visibilitychange", tick);
    return () => { stop = true; clearInterval(id); document.removeEventListener("visibilitychange", tick); };
  }, [endpoint, ms]);
  return { data, stale };
}

export function StaleNote({ stale }: { stale: boolean }) {
  return stale ? <p className="callout callout--warn" role="status">Reconnecting — showing the last update.</p> : null;
}
