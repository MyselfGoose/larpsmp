import { test } from "node:test";
import assert from "node:assert/strict";
import { stripModel } from "./live.ts";

const now = new Date("2026-12-31T12:00:00Z");
const fresh = new Date("2026-12-31T11:59:55Z");
const teams = new Map([["t1", "Red"]]);

test("no row or stale heartbeat", () => {
  assert.equal(stripModel(null, teams, now).state, "offline");
  assert.equal(stripModel({ beat_at: new Date("2026-12-31T11:58:00Z"), runtime: {}, frozen_at: null, results_published_at: null }, teams, now).state, "offline");
  assert.equal(stripModel({ beat_at: null, runtime: {}, frozen_at: null, results_published_at: null }, teams, now).state, "offline");
});

test("idle when nothing is live", () => {
  assert.equal(stripModel({ beat_at: fresh, runtime: { capture: { active: false } }, frozen_at: null, results_published_at: null }, teams, now).state, "idle");
});

test("capture names the holding team and floors percent", () => {
  const m = stripModel({ beat_at: fresh, runtime: { capture: { active: true, pointId: "B", teamId: "t1", percent: 64.9 } }, frozen_at: null, results_published_at: null }, teams, now);
  assert.equal(m.state, "live");
  assert.deepEqual(m.items, ["Capture at B · Red holding 64%"]);
});

test("capture prefers the point's display name over its id", () => {
  const m = stripModel({ beat_at: fresh, runtime: { capture: { active: true, pointId: "quarry", pointName: "The Quarry" } }, frozen_at: null, results_published_at: null }, teams, now);
  assert.deepEqual(m.items, ["Capture at The Quarry · contested"]);
});

test("frozen, cutoff and results take precedence; hostile values ignored", () => {
  assert.equal(stripModel({ beat_at: fresh, runtime: { moneyFrozen: true }, frozen_at: null, results_published_at: null }, teams, now).state, "frozen");
  assert.equal(stripModel({ beat_at: null, runtime: {}, frozen_at: now, results_published_at: null }, teams, now).label, "Bank closed");
  assert.equal(stripModel({ beat_at: null, runtime: {}, frozen_at: now, results_published_at: now }, teams, now).state, "closed");
  const m = stripModel({ beat_at: fresh, runtime: { capture: { active: true, pointId: "x".repeat(200), percent: "<b>" } }, frozen_at: null, results_published_at: null }, teams, now);
  assert.deepEqual(m.items, ["Capture at a point · contested"]);
});
