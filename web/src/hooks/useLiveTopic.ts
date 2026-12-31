"use client";

import { useEffect, useRef, useCallback, useState } from "react";
import { useRouter } from "next/navigation";

interface PulseResponse {
  versions: Record<string, string>;
  seq: number;
  serverNow: string;
}

const ACTIVE_INTERVAL = 2000;
const IDLE_INTERVAL = 15000;
const STALE_THRESHOLD = 3;

export function useLiveTopic(topics: string[]) {
  const router = useRouter();
  const versionsRef = useRef<Record<string, string>>({});
  const missedRef = useRef(0);
  const [stale, setStale] = useState(false);

  const poll = useCallback(async () => {
    try {
      const res = await fetch("/api/pulse", { cache: "no-store" });
      if (!res.ok) {
        missedRef.current += 1;
        if (missedRef.current >= STALE_THRESHOLD) setStale(true);
        return;
      }
      const data: PulseResponse = await res.json();
      missedRef.current = 0;
      setStale(false);

      let changed = false;
      for (const topic of topics) {
        const newVersion = data.versions[topic];
        if (newVersion && newVersion !== versionsRef.current[topic]) {
          changed = true;
        }
      }
      versionsRef.current = data.versions;

      if (changed) {
        router.refresh();
      }
    } catch {
      missedRef.current += 1;
      if (missedRef.current >= STALE_THRESHOLD) setStale(true);
    }
  }, [topics, router]);

  useEffect(() => {
    let interval: ReturnType<typeof setInterval>;
    let visible = !document.hidden;

    function start() {
      interval = setInterval(poll, visible ? ACTIVE_INTERVAL : IDLE_INTERVAL);
    }

    function handleVisibility() {
      visible = !document.hidden;
      clearInterval(interval);
      start();
    }

    start();
    document.addEventListener("visibilitychange", handleVisibility);

    return () => {
      clearInterval(interval);
      document.removeEventListener("visibilitychange", handleVisibility);
    };
  }, [poll]);

  return { stale };
}
