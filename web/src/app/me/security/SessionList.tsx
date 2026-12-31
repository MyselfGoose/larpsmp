"use client";

import { useActionState } from "react";
import { revokeSessionAction } from "../actions";

interface SessionItem {
  id: string;
  createdAt: Date;
  lastSeenAt: Date;
  uaSummary: string | null;
  isCurrent: boolean;
}

export function SessionList({ sessions }: { sessions: SessionItem[] }) {
  if (sessions.length === 0) {
    return <p>No active sessions.</p>;
  }

  return (
    <ul className="session-list">
      {sessions.map((s) => (
        <SessionRow key={s.id} session={s} />
      ))}
    </ul>
  );
}

function SessionRow({ session }: { session: SessionItem }) {
  const [state, formAction, isPending] = useActionState(revokeSessionAction, {});

  if (state.success) {
    return (
      <li className="session-item revoked">
        <span>Session revoked.</span>
      </li>
    );
  }

  return (
    <li className="session-item">
      <div className="session-info">
        <span className="session-label">
          {session.isCurrent ? "This session" : "Web session"}
        </span>
        <span className="session-ua">{session.uaSummary ?? "Unknown browser"}</span>
        <span className="session-time">
          Last active: {new Date(session.lastSeenAt).toLocaleString()}
        </span>
      </div>
      {!session.isCurrent && (
        <form action={formAction}>
          <input type="hidden" name="sessionId" value={session.id} />
          <button type="submit" disabled={isPending} className="btn-danger-small">
            {isPending ? "Revoking…" : "Revoke"}
          </button>
          {state.error && <span className="form-error">{state.error}</span>}
        </form>
      )}
    </li>
  );
}
