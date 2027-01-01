import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { CommandForm } from "@/components/CommandForm";
import { OpsHead } from "@/components/ops/OpsHead";
import { requireCapability } from "@/lib/dal";
import { formatWhen } from "@/lib/format";
import { listPolicy, getCompetitionState } from "@/lib/private/ops";
import { POLICY_SETTINGS, CHOICE_LABELS, describeValue, effectiveValue, type PolicySetting } from "@/lib/policy-settings";

export const metadata: Metadata = { title: "Policy — Ops" };
export const dynamic = "force-dynamic";

function optionsFor(setting: PolicySetting): { value: string; label: string }[] | undefined {
  if (setting.type === "choice") return setting.choices!.map((c) => ({ value: c, label: CHOICE_LABELS[c] ?? c }));
  if (setting.type === "bool") return ["true", "false"].map((c) => ({ value: c, label: CHOICE_LABELS[c]! }));
  return undefined;
}

export default async function PolicyPage() {
  const session = await requireCapability("admin");
  if (!session.isOperator) redirect("/ops");
  const [stored, comp] = await Promise.all([listPolicy(), getCompetitionState()]);
  const byKey = new Map(stored.map((r) => [r.key, r]));
  const groups = [...new Set(POLICY_SETTINGS.map((s) => s.group))];

  return (
    <>
      <OpsHead title="Policy">
        Rules for what admins may do and what the public site reveals. A change applies within about ten seconds, with no restart, and is recorded in the audit log with your name.
        Anything not set here uses the default shown.
      </OpsHead>
      {groups.map((group) => (
        <section key={group} aria-labelledby={`g-${group.replace(/\s+/g, "-")}`} style={{ marginBottom: 32 }}>
          <h2 className="section__title" id={`g-${group.replace(/\s+/g, "-")}`} style={{ margin: "0 0 12px" }}>{group}</h2>
          <div className="grid grid--2">
            {POLICY_SETTINGS.filter((s) => s.group === group).map((setting) => {
              const row = byKey.get(setting.key);
              const current = effectiveValue(setting, row?.value);
              const options = optionsFor(setting);
              return (
                <div key={setting.key}>
                  <CommandForm
                    type="policy.set"
                    title={setting.label}
                    description={setting.help}
                    submitLabel="Save"
                    revalidate="/ops/policy"
                    fields={{
                      setting: { value: setting.key },
                      value: {
                        label: setting.type === "int" ? `New value (${setting.min} to ${setting.max})` : "New value",
                        ...(options ? { options, selected: current } : { placeholder: current }),
                      },
                    }}
                  />
                  {row && (
                    <CommandForm
                      type="policy.set"
                      submitLabel="Reset to default"
                      bare
                      confirm={`Restores “${setting.label}” to its default.`}
                      revalidate="/ops/policy"
                      fields={{ setting: { value: setting.key }, value: { value: "default" } }}
                    />
                  )}
                  <p className="muted" style={{ margin: "8px 0 0", fontSize: "var(--text-sm, 0.875rem)" }}>
                    Now: <strong>{describeValue(setting, current)}</strong>
                    {row ? ` · set by ${row.updatedBy ?? "an operator"}, ${formatWhen(row.updatedAt, comp.timezone)}` : " · default"}
                  </p>
                </div>
              );
            })}
          </div>
        </section>
      ))}
    </>
  );
}
