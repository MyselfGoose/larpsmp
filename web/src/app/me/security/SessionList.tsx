"use client";

import { useActionState } from "react";
import { revokeSessionAction } from "../actions";

interface SessionItem { id: string; createdAt: Date; lastSeenAt: Date; uaSummary: string | null; isCurrent: boolean }

const when = (d: Date) => new Date(d).toLocaleString("en-GB", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit", timeZone: "Europe/London" });

export function SessionList({ sessions }: { sessions: SessionItem[] }) {
  if (sessions.length === 0) return <p className="muted">No active web sessions.</p>;
  return <ul className="rows">{sessions.map((s) => <SessionRow key={s.id} session={s} />)}</ul>;
}

function SessionRow({ session }: { session: SessionItem }) {
  const [state, formAction, isPending] = useActionState(revokeSessionAction, {});
  return (
    <li className="row" style={{ gridTemplateColumns: "minmax(0,1fr) auto" }}>
      <span className="row__who"><span>{session.uaSummary ?? "Unknown browser"}<span className="row__sub">{session.isCurrent ? "This browser · " : ""}Last active {when(session.lastSeenAt)} · signed in {when(session.createdAt)}</span></span></span>
      <span className="row__value">
        {state.success ? <span className="chip chip--ok">Signed out</span> : session.isCurrent ? null : (
          <form action={formAction}>
            <input type="hidden" name="sessionId" value={session.id} />
            <button type="submit" disabled={isPending} className="button button--sm button--danger">{isPending ? "Signing out…" : "Sign out"}</button>
            {state.error ? <span className="cmd-form__error" role="alert"> {state.error}</span> : null}
          </form>
        )}
      </span>
    </li>
  );
}
