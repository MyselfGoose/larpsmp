"use client";

import { useActionState } from "react";
import { submitMoneyAction, type MoneyActionResult } from "./actions";

const initialState: MoneyActionResult = { ok: false };

function formAction(
  _prev: MoneyActionResult,
  formData: FormData,
): Promise<MoneyActionResult> {
  return submitMoneyAction(formData);
}

export function MoneyForm({
  accounts,
}: {
  accounts: { id: string; username: string; balance: number; teamName: string | null }[];
}) {
  const [state, dispatch, pending] = useActionState(formAction, initialState);

  return (
    <div className="ops-economy-form">
      <form action={dispatch}>
        <div className="ops-form-row">
          <label htmlFor="action">Action</label>
          <select id="action" name="action" required>
            <option value="give">Give</option>
            <option value="take">Take</option>
            <option value="set">Set</option>
          </select>
        </div>

        <div className="ops-form-row">
          <label htmlFor="targetAccountId">Account</label>
          <select id="targetAccountId" name="targetAccountId" required>
            <option value="">Select account...</option>
            {accounts.map((a) => (
              <option key={a.id} value={a.id}>
                {a.username} — ${a.balance.toLocaleString()}
                {a.teamName ? ` (${a.teamName})` : ""}
              </option>
            ))}
          </select>
        </div>

        <div className="ops-form-row">
          <label htmlFor="amount">Amount ($)</label>
          <input
            id="amount"
            name="amount"
            type="number"
            min="0"
            step="1"
            required
            placeholder="0"
          />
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
            placeholder="Required: why this change?"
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
          <p>Status: <strong>{state.status}</strong></p>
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
