"use client";

import { useActionState, useEffect, useId, useRef, useState } from "react";
import { executeCommandAction } from "@/app/actions/commands";
import { findCommand } from "@/lib/command-manifest";
import type { CommandView } from "@/lib/run-command";
import { CommandStatus } from "./CommandStatus";

export interface FieldOverride {
  label?: string;
  /** Choices for a username/token field (e.g. players, teams). */
  options?: { value: string; label: string }[];
  placeholder?: string;
  /** Fixed value: rendered as hidden input. */
  value?: string;
  /** Preselected option for a select (the user can still change it). */
  selected?: string;
  /** Prefilled value for a text, number or date-time input (edit forms). For a date-time, an ISO instant. */
  defaultValue?: string;
  help?: string;
}

/** A datetime-local input prefilled from an ISO instant, shown in the browser's own zone (set after mount to avoid a hydration mismatch). */
function InstantInput({ id, name, required, iso }: { id: string; name: string; required: boolean; iso?: string }) {
  const ref = useRef<HTMLInputElement>(null);
  useEffect(() => {
    if (!iso || !ref.current) return;
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return;
    const pad = (n: number) => String(n).padStart(2, "0");
    ref.current.value = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
  }, [iso]);
  return <input ref={ref} id={id} type="datetime-local" data-instant={name} required={required} />;
}

export interface CommandFormProps {
  type: string;
  title?: string;
  description?: string;
  submitLabel?: string;
  fields?: Record<string, FieldOverride>;
  /** Ask for an explicit confirmation before sending (destructive or high-impact). */
  confirm?: string;
  danger?: boolean;
  revalidate?: string;
  compact?: boolean;
  /** One-click control: just the button (no reason box unless the command requires one). */
  bare?: boolean;
}

function newKey(): string {
  return typeof crypto !== "undefined" && "randomUUID" in crypto
    ? crypto.randomUUID()
    : `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 12)}`;
}

/**
 * Form for one manifest command: inputs come from the shared manifest, a fresh idempotency key
 * per attempt makes double-clicks and retries safe, and the result is shown inline.
 */
export function CommandForm(props: CommandFormProps) {
  const spec = findCommand(props.type);
  const [state, dispatch, pending] = useActionState(executeCommandAction, null);
  const [key, setKey] = useState(newKey);
  const [armed, setArmed] = useState(false);
  const formRef = useRef<HTMLFormElement>(null);
  const uid = useId();

  // After a final answer (or a refusal before queueing), the next submit is a new command.
  const [seen, setSeen] = useState(state);
  if (state !== seen) {
    setSeen(state);
    if (state && ((state.status && state.status !== "PENDING" && state.status !== "PROCESSING") || !state.commandId)) {
      setKey(newKey());
      setArmed(false);
    }
  }

  if (!spec) return <p className="cmd-form__error">Unknown command {props.type}</p>;
  const params = Object.entries(spec.params);
  const showReason = spec.reasonRequired || (!props.bare && (spec.cap === "admin" || spec.cap === "operator"));
  const stepUpAlways = spec.stepUp === true;
  const stepUpOver = Object.entries(spec.stepUpOver ?? {});

  function onSubmit(e: React.FormEvent<HTMLFormElement>) {
    if (props.confirm && !armed) {
      e.preventDefault();
      setArmed(true);
      return;
    }
    // datetime-local has no zone: convert to an ISO instant in the admin's browser zone.
    const form = e.currentTarget;
    for (const input of Array.from(form.querySelectorAll<HTMLInputElement>("input[data-instant]"))) {
      const target = form.querySelector<HTMLInputElement>(`input[name="${input.dataset.instant}"]`);
      if (target) target.value = input.value ? new Date(input.value).toISOString() : "";
    }
  }

  return (
    <div className={`cmd-form${props.danger ? " cmd-form--danger" : ""}${props.compact ? " cmd-form--compact" : ""}${props.bare ? " cmd-form--bare" : ""}`}>
      {(props.title || props.description) && (
        <div className="cmd-form__intro">
          {props.title && <h3 className="cmd-form__title">{props.title}</h3>}
          {props.description && <p className="cmd-form__desc">{props.description}</p>}
        </div>
      )}
      <form ref={formRef} action={dispatch} onSubmit={onSubmit} className="cmd-form__body">
        <input type="hidden" name="__type" value={props.type} />
        <input type="hidden" name="__key" value={key} />
        {props.revalidate && <input type="hidden" name="__revalidate" value={props.revalidate} />}
        {params.map(([name, p]) => {
          const o = props.fields?.[name] ?? {};
          const id = `${uid}-${name}`;
          const label = o.label ?? name.replace(/([A-Z])/g, " $1").replace(/^./, (c) => c.toUpperCase());
          if (o.value !== undefined) return <input key={name} type="hidden" name={name} value={o.value} />;
          let control: React.ReactNode;
          if (p.kind === "enum") {
            control = (
              <select id={id} name={name} required={!p.optional} defaultValue={o.selected ?? ""}>
                <option value="" disabled={!p.optional}>{p.optional ? "(none)" : "Choose…"}</option>
                {(o.options ?? p.values!.map((v) => ({ value: v, label: v.replace(/_/g, " ") }))).map((v) => <option key={v.value} value={v.value}>{v.label}</option>)}
              </select>
            );
          } else if (o.options) {
            control = (
              <select id={id} name={name} required={!p.optional} defaultValue={o.selected && o.options.some((v) => v.value === o.selected) ? o.selected : ""}>
                <option value="" disabled={!p.optional}>{p.optional ? "(any)" : "Choose…"}</option>
                {o.options.map((v) => <option key={v.value} value={v.value}>{v.label}</option>)}
              </select>
            );
          } else if (p.kind === "int") {
            control = (
              <input id={id} name={name} type="number" inputMode="numeric" step={1} min={p.min} max={p.max}
                required={!p.optional} placeholder={o.placeholder} defaultValue={o.defaultValue} />
            );
          } else if (p.kind === "instant") {
            return (
              <div className="cmd-field" key={name}>
                <label htmlFor={id}>{label}{p.optional && <span className="cmd-field__opt"> optional</span>}</label>
                <InstantInput id={id} name={name} required={!p.optional} iso={o.defaultValue} />
                <input type="hidden" name={name} />
                {o.help && <p className="cmd-field__help">{o.help}</p>}
              </div>
            );
          } else {
            const max = p.kind === "text" ? p.max ?? 64 : p.kind === "username" ? 16 : p.kind === "token" ? Math.min(32, p.max ?? 32) : undefined;
            control = (
              <input id={id} name={name} type="text" autoComplete="off" spellCheck={false} maxLength={max}
                required={!p.optional} defaultValue={o.defaultValue} placeholder={o.placeholder ?? (p.kind === "username" ? "Minecraft name" : undefined)} />
            );
          }
          return (
            <div className="cmd-field" key={name}>
              <label htmlFor={id}>{label}{p.optional && <span className="cmd-field__opt"> optional</span>}</label>
              {control}
              {o.help && <p className="cmd-field__help">{o.help}</p>}
            </div>
          );
        })}
        {showReason && (
          <div className="cmd-field cmd-field--wide">
            <label htmlFor={`${uid}-reason`}>
              Reason{!spec.reasonRequired && <span className="cmd-field__opt"> optional</span>}
            </label>
            <input id={`${uid}-reason`} name="__reason" type="text" maxLength={200} required={spec.reasonRequired}
              placeholder={spec.reasonRequired ? "Shown in the audit log" : "For the audit log"} />
          </div>
        )}
        <div className="cmd-form__actions">
          <button type="submit" disabled={pending}
            className={`button ${props.danger ? "button--danger" : props.bare ? "" : "button--primary"}`}>
            {pending ? "Sending…" : armed ? `Confirm: ${props.submitLabel ?? "Send"}` : props.submitLabel ?? "Send"}
          </button>
          {armed && !pending && (
            <button type="button" className="button button--ghost" onClick={() => setArmed(false)}>Cancel</button>
          )}
          {(stepUpAlways || stepUpOver.length > 0) && (
            <span className="cmd-form__note">
              {stepUpAlways ? "Needs a fresh email code (30 min)" : `Fresh email code needed above ${stepUpOver.map(([k, v]) => `${k} ${v}`).join(", ")}`}
            </span>
          )}
        </div>
        {armed && props.confirm && <p className="cmd-form__confirm" role="alert">{props.confirm}</p>}
      </form>
      {state && <CommandStatus view={state as CommandView} />}
    </div>
  );
}

