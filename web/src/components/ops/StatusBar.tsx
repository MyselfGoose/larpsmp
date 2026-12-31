import Link from "next/link";
import { elevationLeftMs, type OpsStatus } from "@/lib/private/ops";
import type { WebSession } from "@/lib/session";

export function StatusBar({ status, session }: { status: OpsStatus; session: WebSession }) {
  const elevatedLeft = elevationLeftMs(session.mfaVerifiedAt);
  return (
    <div className="console__status" role="status">
      <span className={`chip ${status.online ? "chip--ok" : "chip--error"}`}>{status.online ? "Server online" : status.ageSeconds == null ? "No heartbeat yet" : `Offline · last beat ${status.ageSeconds}s ago`}</span>
      {status.online ? (
        <>
          <span>Processor <strong>{status.processorState}</strong></span>
          <span>Players <strong>{status.onlineCount}</strong></span>
          {status.tps != null ? <span>TPS <strong>{status.tps.toFixed(1)}</strong></span> : null}
          <span>Queue <strong>{status.queueDepth}</strong></span>
        </>
      ) : <span>Commands will wait in the queue and expire if the server doesn’t pick them up in time.</span>}
      {status.moneyFrozen ? <span className="chip chip--warn">Money frozen</span> : null}
      <span style={{ marginLeft: "auto" }}>
        {elevatedLeft > 0 ? <>Elevated · <strong>{Math.floor(elevatedLeft / 3600_000)}h {Math.floor((elevatedLeft % 3600_000) / 60_000)}m</strong> left</> : <Link href="/ops/elevate">Not elevated</Link>}
      </span>
    </div>
  );
}
