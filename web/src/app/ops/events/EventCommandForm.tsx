"use client";

import { useActionState } from "react";
import { submitEventCommand, type EventCommandResult } from "./actions";

const initialState: EventCommandResult = { ok: false };

function formAction(
  _prev: EventCommandResult,
  formData: FormData,
): Promise<EventCommandResult> {
  return submitEventCommand(formData);
}

export interface EventAction {
  type: string;
  label: string;
  description?: string;
}

export function EventCommandForm({ actions }: { actions: EventAction[] }) {
  const [state, dispatch, pending] = useActionState(formAction, initialState);

  if (actions.length === 0) return null;

  return (
    <div className="ops-economy-form">
      <form action={dispatch}>
        <div className="ops-form-row">
          <label htmlFor="commandType">Action</label>
          <select id="commandType" name="commandType" required>
            {actions.map((a) => (
              <option key={a.type} value={a.type}>
                {a.label}
              </option>
            ))}
          </select>
        </div>

        <div className="ops-form-row">
          <label htmlFor="reason">Reason</label>
          <input
            id="reason"
            name="reason"
            type="text"
            required
            minLength={1}
            maxLength={500}
            placeholder="Required: why this action?"
          />
        </div>

        <button type="submit" disabled={pending} className="button button--primary">
          {pending ? "Submitting..." : "Submit command"}
        </button>
      </form>

      {state.commandId && (
        <div className={`ops-command-status ${state.status === "APPLIED" ? "ops-command-status--applied" : ""}`}>
          <p>
            Command submitted: <code>{state.commandId.slice(0, 8)}</code>
          </p>
          <p>Status: <strong>{state.status ?? "PENDING"}</strong></p>
          <p className="me-empty">
            The plugin must be online to process this command.
          </p>
        </div>
      )}

      {state.error && (
        <div className="ops-command-status ops-command-status--error">
          <p>{state.error}</p>
        </div>
      )}
    </div>
  );
}
