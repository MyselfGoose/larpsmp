import "server-only";
import { getHeartbeat } from "@/lib/commands";

export interface EventHeartbeat {
  online: boolean;
  stale: boolean;
  ageSeconds: number;
  runtime: Record<string, unknown>;
}

export async function getEventHeartbeat(): Promise<EventHeartbeat> {
  const heartbeat = await getHeartbeat();
  if (!heartbeat) {
    return { online: false, stale: true, ageSeconds: 0, runtime: {} };
  }

  const ageMs = Date.now() - heartbeat.beatAt.getTime();
  return {
    online: true,
    stale: ageMs > 15_000,
    ageSeconds: Math.round(ageMs / 1000),
    runtime: heartbeat.runtime,
  };
}
