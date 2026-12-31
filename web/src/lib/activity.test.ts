import { strict as assert } from "node:assert";
import { test } from "node:test";
import {
  assertNoForbiddenFields,
  clampLimit,
  clampOffset,
  toPublicActivityItem,
  activitySentence,
} from "./activity.ts";

test("assertNoForbiddenFields passes a clean public row", () => {
  assert.doesNotThrow(() =>
    assertNoForbiddenFields({
      transaction_id: "x",
      type: "TRANSFER",
      amount: 10,
      source_username: "a",
      destination_username: "b",
      ref_kind: "PAY",
      created_at: new Date(),
    }),
  );
});

test("assertNoForbiddenFields rejects sensitive field names", () => {
  for (const key of [
    "email",
    "password_hash",
    "reason",
    "command",
    "payment_transaction_id",
    "owed_account_id",
    "excluded_payer_ids",
  ]) {
    assert.throws(
      () => assertNoForbiddenFields({ transaction_id: "x", [key]: "leak" }),
      new RegExp(key),
      `expected ${key} to be rejected`,
    );
  }
});

test("toPublicActivityItem whitelists public fields and ISO-formats the time", () => {
  const when = new Date("2026-05-01T10:00:00Z");
  const item = toPublicActivityItem({
    transaction_id: "tx1",
    type: "CAPTURE_REWARD",
    amount: 50,
    source_username: null,
    destination_username: "winner",
    ref_kind: "CAPTURE",
    created_at: when,
    victim_username: null,
    amount_masked: false,
  });
  assert.deepEqual(item, {
    id: "tx1",
    type: "CAPTURE_REWARD",
    amount: 50,
    source: null,
    destination: "winner",
    victim: null,
    refKind: "CAPTURE",
    at: "2026-05-01T10:00:00.000Z",
  });
});

test("toPublicActivityItem never forwards a masked amount", () => {
  const item = toPublicActivityItem({
    transaction_id: "tx2",
    type: "TRANSFER",
    amount: 40, // defensive: even if a value slipped through, the mask flag wins
    source_username: "hidden",
    destination_username: "other",
    ref_kind: null,
    created_at: new Date("2026-05-01T10:00:00Z"),
    victim_username: null,
    amount_masked: true,
  });
  assert.equal(item.amount, null);
});

test("clampLimit applies default and bounds", () => {
  assert.equal(clampLimit(undefined), 50);
  assert.equal(clampLimit(NaN), 50);
  assert.equal(clampLimit(0), 1);
  assert.equal(clampLimit(25), 25);
  assert.equal(clampLimit(500), 100);
  assert.equal(clampLimit(10.9), 10);
});

test("clampOffset floors to a non-negative integer", () => {
  assert.equal(clampOffset(undefined), 0);
  assert.equal(clampOffset(-5), 0);
  assert.equal(clampOffset(NaN), 0);
  assert.equal(clampOffset(50), 50);
  assert.equal(clampOffset(50.7), 50);
});

test("admin ADD names the credited wallet (stored as source), never 'null'", () => {
  const s = activitySentence({ id: "1", type: "ADD", amount: 25, source: "tom", destination: null, victim: null, refKind: null, at: "2026-12-31T00:00:00Z" });
  assert.deepEqual(s, ["The bank credited ", { player: "tom" }]);
});
