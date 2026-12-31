import type { Metadata } from "next";
import { requireCapability } from "@/lib/dal";
import { getHeartbeat } from "@/lib/commands";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Events — Ops",
};

interface EventRuntime {
  phase?: string;
  startedAt?: string;
  [key: string]: unknown;
}

const EVENT_KINDS = [
  { key: "capture", label: "Capture", href: "/ops/events/capture" },
  { key: "auction", label: "Auction", href: "/ops/events/auction" },
  { key: "aceHunt", label: "Ace Hunt", href: "/ops/events/ace-hunt" },
  { key: "gladiator", label: "Gladiators", href: "/ops/events/gladiator" },
  { key: "finale", label: "Finale", href: "/ops/events/finale" },
] as const;

function phaseLabel(phase: string | undefined): string {
  if (!phase) return "Idle";
  return phase.replace(/_/g, " ").replace(/\b\w/g, (c) => c.toUpperCase());
}

export default async function EventsOpsPage() {
  await requireCapability("admin");
  const heartbeat = await getHeartbeat();
  const runtime = heartbeat?.runtime ?? {};

  return (
    <div className="ops-page">
      <h1>Event Operations</h1>
      <p className="me-subtitle">
        <Link href="/ops">&larr; Ops</Link>
      </p>

      {!heartbeat && (
        <p className="me-empty">
          Server offline — no heartbeat. Event state unavailable.
        </p>
      )}

      <div className="ops-event-grid">
        {EVENT_KINDS.map(({ key, label, href }) => {
          const ev = runtime[key] as EventRuntime | undefined;
          const phase = ev?.phase;
          const isLive = phase && phase !== "IDLE" && phase !== "STOPPED" && phase !== "ENDED";

          return (
            <Link key={key} href={href} className="ops-event-card">
              <h2>{label}</h2>
              <div className={`ops-event-phase ${isLive ? "ops-event-phase--live" : ""}`}>
                {phaseLabel(phase)}
              </div>
              {ev?.startedAt && (
                <p className="ops-status">
                  Started: {new Date(ev.startedAt as string).toLocaleString()}
                </p>
              )}
            </Link>
          );
        })}
      </div>
    </div>
  );
}
