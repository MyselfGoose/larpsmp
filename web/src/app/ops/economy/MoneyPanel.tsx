"use client";

import { useActionState, useMemo, useState } from "react";
import { executeCommandAction } from "@/app/actions/commands";
import { CommandStatus } from "@/components/CommandStatus";

export interface MoneyAccount {
  username: string;
  balance: number;
  teamName: string | null;
}

type Action = "give" | "take" | "set";

/** Give / take / set money. Set carries the balance the admin saw, so a stale form is refused. */
export function MoneyPanel({ accounts, self }: { accounts: MoneyAccount[]; self: string }) {
  const [state, dispatch, pending] = useActionState(executeCommandAction, null);
  const [action, setAction] = useState<Action>("give");
  const [player, setPlayer] = useState("");
  const [amount, setAmount] = useState("");
  const [key, setKey] = useState(() => crypto.randomUUID());
  const selected = useMemo(() => accounts.find((a) => a.username === player) ?? null, [accounts, player]);

  const [seen, setSeen] = useState(state);
  if (state !== seen) {
    setSeen(state);
    if (state && ((state.status && state.status !== "PENDING" && state.status !== "PROCESSING") || !state.commandId)) setKey(crypto.randomUUID());
  }

  const n = Number(amount);
  const valid = selected && amount !== "" && Number.isInteger(n) && n >= (action === "set" ? 0 : 1);
  const after = !valid || !selected ? null : action === "give" ? selected.balance + n : action === "take" ? selected.balance - n : n;
  // Mirrors the plugin: set, large amounts and any change aimed at your own account need a fresh code.
  const needsStepUp = action === "set" || n > 100 || player.toLowerCase() === self.toLowerCase();

  return (
    <div className="money-panel">
      <div className="segmented" role="radiogroup" aria-label="Action">
        {(["give", "take", "set"] as const).map((a) => (
          <button key={a} type="button" role="radio" aria-checked={action === a}
            className={`segmented__item${action === a ? " is-active" : ""}`} onClick={() => setAction(a)}>
            {a === "give" ? "Give" : a === "take" ? "Take" : "Set to"}
          </button>
        ))}
      </div>
      <form action={dispatch} className="cmd-form__body">
        <input type="hidden" name="__type" value={`money.${action}`} />
        <input type="hidden" name="__key" value={key} />
        <input type="hidden" name="__revalidate" value="/ops/economy" />
        {action === "set" && selected && <input type="hidden" name="expectedBalance" value={selected.balance} />}
        <div className="cmd-field">
          <label htmlFor="money-player">Player</label>
          <select id="money-player" name="player" required value={player} onChange={(e) => setPlayer(e.target.value)}>
            <option value="" disabled>Choose a player…</option>
            {accounts.map((a) => (
              <option key={a.username} value={a.username}>
                {a.username} · ${a.balance.toLocaleString()}{a.teamName ? ` · ${a.teamName}` : ""}
              </option>
            ))}
          </select>
        </div>
        <div className="cmd-field">
          <label htmlFor="money-amount">{action === "set" ? "New balance ($)" : "Amount ($)"}</label>
          <input id="money-amount" name="amount" type="number" inputMode="numeric" step={1}
            min={action === "set" ? 0 : 1} max={1_000_000} required value={amount}
            onChange={(e) => setAmount(e.target.value)} />
        </div>
        <div className="cmd-field cmd-field--wide">
          <label htmlFor="money-reason">Reason</label>
          <input id="money-reason" name="__reason" type="text" required maxLength={200} placeholder="Shown in the audit log" />
        </div>
        <div className="money-panel__preview" aria-live="polite">
          {selected ? (
            <>
              <span>${selected.balance.toLocaleString()}</span>
              <span aria-hidden>→</span>
              <strong className={after != null && after < 0 ? "is-negative" : ""}>
                {after == null ? "…" : `$${after.toLocaleString()}`}
              </strong>
              {after != null && after < 0 && <em>Not enough money: this will be refused.</em>}
            </>
          ) : <span className="muted">Pick a player to preview the change.</span>}
        </div>
        <div className="cmd-form__actions">
          <button type="submit" className="button button--primary" disabled={pending || !valid}>
            {pending ? "Sending…" : action === "give" ? "Give money" : action === "take" ? "Take money" : "Set balance"}
          </button>
          {needsStepUp && <span className="cmd-form__note">Needs a fresh email code (30 min)</span>}
        </div>
      </form>
      {state && <CommandStatus view={state} />}
    </div>
  );
}
