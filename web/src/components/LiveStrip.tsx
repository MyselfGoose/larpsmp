"use client";

import { useEffect, useState } from "react";
import type { StripModel } from "@/lib/live";

/** Flat live bar under the masthead. Absent when nothing is live; polls every 10 s while visible. */
export function LiveStrip({ initial }: { initial: StripModel }) {
  const [m, setM] = useState(initial);
  useEffect(() => {
    let stop = false;
    async function tick() {
      if (document.visibilityState !== "visible") return;
      try {
        const res = await fetch("/api/live", { cache: "no-store" });
        const next = (await res.json()) as StripModel;
        if (!stop && next && typeof next.state === "string") setM(next);
      } catch {
        /* keep last state */
      }
    }
    const id = setInterval(tick, 10_000);
    document.addEventListener("visibilitychange", tick);
    return () => { stop = true; clearInterval(id); document.removeEventListener("visibilitychange", tick); };
  }, []);

  if (m.state === "idle") return null;
  const cls = m.state === "offline" ? "strip strip--offline" : m.state === "frozen" || m.state === "closed" ? "strip strip--frozen" : "strip";
  return (
    <div className={cls} role="status" aria-live="polite">
      <div className="container strip__inner">
        <span className="strip__state"><span className="strip__dot" aria-hidden="true" />{m.label}</span>
        {m.items.map((it, i) => (
          <span key={i}><span className="strip__sep" aria-hidden="true">·</span> {it}</span>
        ))}
      </div>
    </div>
  );
}
