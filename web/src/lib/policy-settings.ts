import catalog from "./policy-settings.json" with { type: "json" };

export interface PolicySetting {
  key: string;
  group: string;
  label: string;
  help: string;
  type: "choice" | "int" | "bool";
  default: string;
  choices?: string[];
  min?: number;
  max?: number;
}

/** Shared with the plugin (src/main/resources/policy-settings.json): the plugin is the authority on values. */
export const POLICY_SETTINGS = catalog as PolicySetting[];

export const CHOICE_LABELS: Record<string, string> = {
  deny: "Deny",
  step_up: "Needs email code",
  allow: "Allow",
  true: "On",
  false: "Off",
};

/** What the plugin does with a stored value: invalid or missing means the default. */
export function effectiveValue(setting: PolicySetting, stored: string | undefined): string {
  if (stored === undefined) return setting.default;
  if (setting.type === "choice") return setting.choices!.includes(stored) ? stored : setting.default;
  if (setting.type === "bool") return stored === "true" || stored === "false" ? stored : setting.default;
  const n = Number(stored);
  return Number.isInteger(n) && n >= (setting.min ?? 0) && n <= (setting.max ?? Number.MAX_SAFE_INTEGER) ? String(n) : setting.default;
}

export function describeValue(setting: PolicySetting, value: string): string {
  if (setting.type !== "int") return CHOICE_LABELS[value] ?? value;
  if (setting.key.endsWith("minutes")) return `${value} min`;
  if (setting.key.includes("commands")) return value;
  if (setting.key.endsWith("cap") && value === "0") return "No cap";
  return `$${value}`;
}
