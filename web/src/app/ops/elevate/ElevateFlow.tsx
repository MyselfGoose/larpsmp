"use client";

import { useRef, useState, useTransition } from "react";
import { useRouter } from "next/navigation";
import { requestMfaCodeAction, verifyMfaCodeAction } from "@/app/actions/commands";
import type { CommandView } from "@/lib/run-command";

function key() {
  return crypto.randomUUID();
}

export function ElevateFlow({ purpose, next, disabled, username }: {
  purpose: "elevate" | "step_up"; next: string; disabled: boolean; username: string;
}) {
  const router = useRouter();
  const [pending, start] = useTransition();
  const [sent, setSent] = useState<CommandView | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [coolingDown, setCoolingDown] = useState(false);
  function cooldown(ms: number) {
    setCoolingDown(true);
    setTimeout(() => setCoolingDown(false), ms);
  }
  const codeRef = useRef<HTMLInputElement>(null);

  function send() {
    setError(null);
    start(async () => {
      const view = await requestMfaCodeAction(purpose, key());
      if (view.ok) {
        setSent(view);
        cooldown(60_000);
        setTimeout(() => codeRef.current?.focus(), 50);
      } else {
        const retry = Number(view.result?.retryAfterSeconds ?? 0);
        if (view.errorCode === "cooldown" && retry > 0) {
          cooldown(retry * 1000);
          // A short cooldown means a code went out a moment ago: let them type it. The hourly cap
          // means no new code is coming, so don't pretend one was sent.
          if (retry <= 120) setSent((s) => s ?? { ok: true, message: "A code was already sent." });
        }
        setError(view.message ?? "Could not send a code.");
      }
    });
  }

  function verify(form: FormData) {
    setError(null);
    const code = String(form.get("code") ?? "");
    start(async () => {
      const view = await verifyMfaCodeAction(purpose, code, key());
      if (view.ok) {
        router.replace(next);
        router.refresh();
      } else {
        setError(view.message ?? "That code did not work.");
        if (codeRef.current) {
          codeRef.current.value = "";
          codeRef.current.focus();
        }
      }
    });
  }

  const masked = typeof sent?.result?.maskedEmail === "string" ? sent.result.maskedEmail : null;

  return (
    <div className="elevate__card">
      <ol className="elevate__steps">
        <li className={sent ? "is-done" : "is-current"}>
          <span className="elevate__step-label">Send a code to {username}&apos;s email</span>
          <button type="button" className={`button ${sent ? "button--ghost" : "button--primary"}`}
            onClick={send} disabled={disabled || pending || coolingDown}>
            {pending && !sent ? "Asking the server…" : sent ? (coolingDown ? "Code sent" : "Send another code") : "Email me a code"}
          </button>
          {masked && <p className="elevate__hint">Sent to <strong>{masked}</strong>. It expires in a few minutes.</p>}
        </li>
        <li className={sent ? "is-current" : ""}>
          <span className="elevate__step-label">Enter the code</span>
          <form action={verify} className="elevate__code">
            <label htmlFor="mfa-code" className="sr-only">Email code</label>
            <input ref={codeRef} id="mfa-code" name="code" inputMode="numeric" autoComplete="one-time-code"
              pattern="[0-9 ]{4,12}" maxLength={12} required disabled={!sent || pending} placeholder="000000" />
            <button type="submit" className="button button--primary" disabled={!sent || pending}>
              {pending && sent ? "Checking…" : "Verify"}
            </button>
          </form>
        </li>
      </ol>
      {error && <p className="callout callout--error" role="alert">{error}</p>}
    </div>
  );
}
