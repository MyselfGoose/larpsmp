import { strict as assert } from "node:assert";
import { describe, it } from "node:test";
import { readFileSync } from "node:fs";
import { join, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { POLICY_SETTINGS, effectiveValue } from "./policy-settings.ts";

const here = dirname(fileURLToPath(import.meta.url));

describe("platform policy settings", () => {
  it("is identical to the plugin's copy", () => {
    const plugin = readFileSync(join(here, "../../../src/main/resources/policy-settings.json"), "utf-8");
    assert.equal(readFileSync(join(here, "policy-settings.json"), "utf-8"), plugin);
  });

  it("is exactly what the policy.set command accepts", () => {
    const manifest = JSON.parse(readFileSync(join(here, "web-commands.json"), "utf-8"));
    assert.deepEqual([...manifest.commands["policy.set"].params.setting.values].sort(), POLICY_SETTINGS.map((s) => s.key).sort());
  });

  it("falls back to the default for a missing or invalid stored value", () => {
    const self = POLICY_SETTINGS.find((s) => s.key === "admin.self.money")!;
    assert.equal(effectiveValue(self, undefined), "deny");
    assert.equal(effectiveValue(self, "anything"), "deny");
    assert.equal(effectiveValue(self, "allow"), "allow");
    const window = POLICY_SETTINGS.find((s) => s.key === "admin.money.window_minutes")!;
    assert.equal(effectiveValue(window, "0"), "10");
    assert.equal(effectiveValue(window, "30"), "30");
  });
});
