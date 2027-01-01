import Link from "next/link";
import { stepUpLeftMs } from "@/lib/run-command";
import type { OpsStatus } from "@/lib/private/ops";
import type { WebSession } from "@/lib/session";

export function StatusBar({ status, session }: { status: OpsStatus; session: WebSession }) {
  const verifiedLeft = stepUpLeftMs(session);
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
        Signed in as <strong>{session.username}</strong> · {session.isOperator ? "Operator" : "Admin"}
        {" · "}
        {verifiedLeft > 0 ? <>Verified for sensitive actions · <strong>{Math.ceil(verifiedLeft / 60_000)}m</strong> left</> : <Link href="/ops/verify">Verify for sensitive actions</Link>}
      </span>
    </div>
  );
}
