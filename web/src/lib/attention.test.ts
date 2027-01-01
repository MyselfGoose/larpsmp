import assert from "node:assert/strict";
import test from "node:test";
import { buildAttention, type AttentionInput } from "./attention.ts";

const healthy: AttentionInput = {
  online: true, ageSeconds: 2, processorState: "running", tps: 20, warnings: [], moneyFrozen: false,
  queue: { pending: 0, oldestPendingSeconds: null, failed24h: 0, expired24h: 0, unknown: 0 },
  roster: { competitors: 12, withoutTeam: 0, withoutTier: 0, unverifiedEmail: 0, withoutRole: 0, teamsWithoutCaptain: 0, operators: 1 },
  competition: { finalCutoffAt: null, frozenAt: null, resultsPublishedAt: null },
  now: new Date("2027-01-01T12:00:00Z"),
};

test("a healthy competition has nothing needing attention", () => {
  assert.deepEqual(buildAttention(healthy), []);
});

test("an offline server is the top, dangerous item", () => {
  const items = buildAttention({ ...healthy, online: false, ageSeconds: 90 });
  assert.equal(items[0]?.level, "danger");
  assert.match(items[0]!.text, /stopped responding 90s ago/);
});

test("a stopped processor, unknown outcomes and failures are surfaced, most severe first", () => {
  const items = buildAttention({ ...healthy, processorState: "standby", queue: { ...healthy.queue, unknown: 2, failed24h: 1 } });
  assert.deepEqual(items.map((i) => i.level), ["danger", "danger", "warn"]);
  assert.match(items.map((i) => i.text).join(" "), /unknown outcome/);
});

test("roster gaps are counted and singular/plural is right", () => {
  const items = buildAttention({ ...healthy, roster: { ...healthy.roster, withoutTeam: 1, withoutTier: 3, teamsWithoutCaptain: 2 } });
  const text = items.map((i) => i.text);
  assert.ok(text.includes("1 competitor without a team."));
  assert.ok(text.some((t) => t.startsWith("3 competitors without a tier")));
  assert.ok(text.some((t) => t.startsWith("2 teams without a captain")));
});

test("a passed cutoff with an open bank is dangerous; a close one is informational", () => {
  const passed = buildAttention({ ...healthy, competition: { finalCutoffAt: new Date("2027-01-01T11:00:00Z"), frozenAt: null, resultsPublishedAt: null } });
  assert.equal(passed[0]?.level, "danger");
  const soon = buildAttention({ ...healthy, competition: { finalCutoffAt: new Date("2027-01-01T18:00:00Z"), frozenAt: null, resultsPublishedAt: null } });
  assert.equal(soon[0]?.level, "info");
  assert.match(soon[0]!.text, /in 6 hours/);
});

test("closed bank with unpublished results and a missing operator are flagged", () => {
  const items = buildAttention({ ...healthy, roster: { ...healthy.roster, operators: 0 }, competition: { finalCutoffAt: null, frozenAt: new Date(), resultsPublishedAt: null } });
  assert.ok(items.some((i) => /results are not published/.test(i.text)));
  assert.ok(items.some((i) => /No server operator/.test(i.text)));
});
