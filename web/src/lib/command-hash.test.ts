import { test } from "node:test";
import assert from "node:assert/strict";
import { canonicalJson, payloadHash } from "./command-hash.ts";

test("key order never changes the fingerprint", () => {
  assert.equal(payloadHash("money.give", 1, { player: "tom", amount: 5 }, null, "r"), payloadHash("money.give", 1, { amount: 5, player: "tom" }, null, "r"));
  assert.equal(canonicalJson({ b: { y: 1, x: [2, { d: 1, c: 2 }] }, a: null }), '{"a":null,"b":{"x":[2,{"c":2,"d":1}],"y":1}}');
});

test("any change to what is asked changes the fingerprint", () => {
  const base = payloadHash("money.give", 1, { player: "tom", amount: 5 }, null, "r");
  assert.notEqual(base, payloadHash("money.give", 1, { player: "tom", amount: 6 }, null, "r"));
  assert.notEqual(base, payloadHash("money.take", 1, { player: "tom", amount: 5 }, null, "r"));
  assert.notEqual(base, payloadHash("money.give", 1, { player: "tom", amount: 5 }, null, "other reason"));
  assert.notEqual(base, payloadHash("money.give", 1, { player: "tom", amount: 5 }, { expectedBalance: 1 }, "r"));
  // "5" (string) and 5 (number) are different requests.
  assert.notEqual(base, payloadHash("money.give", 1, { player: "tom", amount: "5" }, null, "r"));
});
