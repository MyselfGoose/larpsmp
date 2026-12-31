import { strict as assert } from "node:assert";
import { describe, it } from "node:test";
import { readFileSync } from "node:fs";
import { join, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { validatePayload, validateReason, requiresStepUp, type Manifest } from "./command-manifest-core.ts";

const here = dirname(fileURLToPath(import.meta.url));
const pluginCopy = readFileSync(join(here, "../../../src/main/resources/web-commands.json"), "utf-8");
const webCopy = readFileSync(join(here, "web-commands.json"), "utf-8");
const manifest = JSON.parse(webCopy) as Manifest;

describe("web command manifest", () => {
  it("is identical to the plugin's copy", () => {
    assert.deepEqual(JSON.parse(webCopy), JSON.parse(pluginCopy),
      "Run: cp src/main/resources/web-commands.json web/src/lib/web-commands.json");
  });

  it("validates like the plugin", () => {
    const give = manifest.commands["money.give"]!;
    assert.deepEqual(validatePayload(give, { player: "Steve_1", amount: "50" }),
      { ok: true, payload: { player: "Steve_1", amount: "50" } });
    assert.equal(validatePayload(give, { player: "a b", amount: 1 }).ok, false);
    assert.equal(validatePayload(give, { player: "a", amount: 0 }).ok, false);
    assert.equal(validatePayload(give, { player: "a", amount: 1, extra: 1 }).ok, false);
    assert.equal(validateReason(give, " ").ok, false);
    assert.equal(validateReason(give, "§c x").ok, false);
    assert.equal(requiresStepUp(give, { amount: "100" }), false);
    assert.equal(requiresStepUp(give, { amount: "101" }), true);
    assert.equal(requiresStepUp(manifest.commands["money.set"]!, {}), true);
  });
});
