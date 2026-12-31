/**
 * Web command manifest (shared contract with the plugin's webqueue/WebCommandCatalog).
 * The plugin is authoritative and re-validates everything; this copy drives forms and gives
 * early, friendly errors. `command-manifest.test.ts` fails if the copy drifts from the plugin's.
 */

export type CommandCapability = "self" | "captain" | "admin_unelevated" | "admin" | "operator";
export type ParamKind = "username" | "token" | "int" | "enum" | "text" | "uuid" | "instant" | "timezone";

export interface ParamSpec {
  kind: ParamKind;
  optional?: boolean;
  min?: number;
  max?: number;
  values?: string[];
}

export interface CommandSpec {
  cap: CommandCapability;
  ttl: number;
  stepUp?: boolean;
  stepUpOver?: Record<string, number>;
  handler?: string;
  args?: string[];
  params: Record<string, ParamSpec>;
  secret?: string[];
  reasonRequired?: boolean;
  target?: string;
}

export interface Manifest {
  protocol: number;
  commands: Record<string, CommandSpec>;
}

const USERNAME = /^[A-Za-z0-9_]{1,16}$/;
const TOKEN = /^[A-Za-z0-9_-]{1,32}$/;
const TEXT_FORBIDDEN = /[\u0000-\u001f\u007f§]/;
export const MAX_REASON_LENGTH = 200;

export type Validated = Record<string, string>;

/** Mirror of WebCommandCatalog.validate: returns normalised string values or an error message. */
export function validatePayload(
  spec: CommandSpec,
  input: Record<string, unknown>,
): { ok: true; payload: Validated } | { ok: false; error: string } {
  for (const key of Object.keys(input)) {
    if (!(key in spec.params)) return { ok: false, error: `Unexpected field '${key}'` };
  }
  const out: Validated = {};
  for (const [name, param] of Object.entries(spec.params)) {
    const raw = input[name];
    const value = raw === undefined || raw === null ? "" : String(raw).trim();
    if (value === "") {
      if (!param.optional) return { ok: false, error: `${name} is required` };
      continue;
    }
    switch (param.kind) {
      case "username":
        if (!USERNAME.test(value)) return { ok: false, error: `${name} is not a valid username` };
        break;
      case "token": {
        const max = Math.min(32, param.max ?? 32);
        if (!TOKEN.test(value) || value.length > max) {
          return { ok: false, error: `${name} must be letters, digits, - or _ (max ${max})` };
        }
        break;
      }
      case "int": {
        if (!/^-?\d+$/.test(value)) return { ok: false, error: `${name} must be a whole number` };
        const n = Number(value);
        if ((param.min !== undefined && n < param.min) || (param.max !== undefined && n > param.max)) {
          return { ok: false, error: `${name} must be between ${param.min} and ${param.max}` };
        }
        break;
      }
      case "enum":
        if (!param.values?.includes(value.toLowerCase())) {
          return { ok: false, error: `${name} must be one of ${param.values?.join(", ")}` };
        }
        out[name] = value.toLowerCase();
        continue;
      case "text": {
        const max = param.max ?? 64;
        if (value.length > max || TEXT_FORBIDDEN.test(value)) {
          return { ok: false, error: `${name} must be 1-${max} printable characters` };
        }
        out[name] = value.replace(/\s+/g, " ");
        continue;
      }
      case "uuid":
        if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value)) {
          return { ok: false, error: `${name} must be a UUID` };
        }
        break;
      case "instant":
        if (Number.isNaN(Date.parse(value)) || !/Z$|[+-]\d{2}:\d{2}$/.test(value)) {
          return { ok: false, error: `${name} must be a date and time` };
        }
        out[name] = new Date(value).toISOString();
        continue;
      case "timezone":
        try {
          new Intl.DateTimeFormat("en", { timeZone: value });
        } catch {
          return { ok: false, error: `${name} must be an IANA time zone` };
        }
        break;
    }
    out[name] = value;
  }
  return { ok: true, payload: out };
}

export function validateReason(spec: CommandSpec, reason: string | null | undefined):
  { ok: true; reason: string | null } | { ok: false; error: string } {
  const trimmed = (reason ?? "").trim();
  if (!trimmed) {
    return spec.reasonRequired ? { ok: false, error: "A reason is required" } : { ok: true, reason: null };
  }
  if (trimmed.length > MAX_REASON_LENGTH || TEXT_FORBIDDEN.test(trimmed)) {
    return { ok: false, error: `Reason must be at most ${MAX_REASON_LENGTH} printable characters` };
  }
  return { ok: true, reason: trimmed.replace(/\s+/g, " ") };
}

export function requiresStepUp(spec: CommandSpec, payload: Validated): boolean {
  if (spec.stepUp) return true;
  for (const [key, limit] of Object.entries(spec.stepUpOver ?? {})) {
    const value = payload[key];
    if (value !== undefined && Number(value) > limit) return true;
  }
  return false;
}

export const TERMINAL_STATUSES = new Set([
  "APPLIED", "REJECTED", "FAILED", "EXPIRED", "CANCELLED", "OUTCOME_UNKNOWN", "APPLIED_UNSAVED",
]);
