"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import type { CommandView } from "@/lib/run-command";

const TERMINAL = new Set(["APPLIED", "REJECTED", "FAILED", "EXPIRED", "CANCELLED", "OUTCOME_UNKNOWN", "APPLIED_UNSAVED"]);

function tone(view: CommandView): "ok" | "wait" | "warn" | "error" {
  if (view.status === "APPLIED") return "ok";
  if (!view.status || view.status === "REJECTED" || view.status === "FAILED") return "error";
  if (TERMINAL.has(view.status)) return "warn";
  return "wait";
}

const LABEL: Record<string, string> = {
  PENDING: "Queued",
  PROCESSING: "Running",
  APPLIED: "Done",
  REJECTED: "Rejected",
  FAILED: "Failed",
  EXPIRED: "Expired",
  CANCELLED: "Cancelled",
  OUTCOME_UNKNOWN: "Unknown outcome",
  APPLIED_UNSAVED: "Applied, not saved",
};

/** Shows a command's state and keeps polling until it is final. */
export function CommandStatus({ view, onFinal }: { view: CommandView; onFinal?: (v: CommandView) => void }) {
  const [current, setCurrent] = useState(view);
  const [shown, setShown] = useState(view);
  if (view !== shown) {
    // A new submission result: adopt it (React's "adjust state on prop change" pattern).
    setShown(view);
    setCurrent(view);
  }

  useEffect(() => {
    if (!current.commandId || !current.status || TERMINAL.has(current.status)) {
      return;
    }
    let cancelled = false;
    const timer = setInterval(async () => {
      const res = await fetch(`/api/commands/${current.commandId}`, { cache: "no-store" }).catch(() => null);
      if (!res || !res.ok || cancelled) return;
      const next = (await res.json()) as CommandView;
      setCurrent(next);
      if (next.status && TERMINAL.has(next.status)) {
        clearInterval(timer);
        onFinal?.(next);
      }
    }, 1000);
    return () => {
      cancelled = true;
      clearInterval(timer);
    };
  }, [current.commandId, current.status, onFinal]);

  const t = tone(current);
  const messages = Array.isArray(current.result?.messages)
    ? (current.result!.messages as { kind: string; text: string }[])
    : [];
  return (
    <div className={`cmd-status cmd-status--${t}`} role="status" aria-live="polite">
      <div className="cmd-status__head">
        <span className="cmd-status__chip">{current.status ? LABEL[current.status] ?? current.status : "Not sent"}</span>
        {current.commandId && <code className="cmd-status__id">{current.commandId.slice(0, 8)}</code>}
      </div>
      {current.message && current.status !== "APPLIED" && <p className="cmd-status__msg">{current.message}</p>}
      {messages.length > 0 && (
        <ul className="cmd-status__log">
          {messages.slice(0, 6).map((m, i) => (
            <li key={i} data-kind={m.kind}>{m.text}</li>
          ))}
        </ul>
      )}
      {current.errorCode === "not_signed_in" && (
        <p className="cmd-status__msg"><Link href="/login">Sign in</Link></p>
      )}
      {(current.errorCode === "mfa_required" || current.errorCode === "step_up_required") && (
        <p className="cmd-status__msg">
          <Link href={`/ops/elevate?${current.errorCode === "step_up_required" ? "purpose=step_up&" : ""}next=${encodeURIComponent(typeof window === "undefined" ? "/ops" : window.location.pathname)}`}>
            Get an email code
          </Link>
        </p>
      )}
    </div>
  );
}
