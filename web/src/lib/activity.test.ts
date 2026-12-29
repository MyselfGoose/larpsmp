import { strict as assert } from "node:assert";
import { test } from "node:test";
import {
  assertNoForbiddenFields,
  clampLimit,
  clampOffset,
  toPublicActivityItem,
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
  });
  assert.deepEqual(item, {
    id: "tx1",
    type: "CAPTURE_REWARD",
    amount: 50,
    source: null,
    destination: "winner",
    refKind: "CAPTURE",
    at: "2026-05-01T10:00:00.000Z",
  });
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
