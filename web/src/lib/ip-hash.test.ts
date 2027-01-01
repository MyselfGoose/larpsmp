import { test } from "node:test";
import assert from "node:assert/strict";
import { hashIpWith } from "./ip-hash.ts";

test("the same address hashes the same under one secret and differently under another", () => {
  assert.equal(hashIpWith("203.0.113.9", "secret-a"), hashIpWith("203.0.113.9", "secret-a"));
  assert.notEqual(hashIpWith("203.0.113.9", "secret-a"), hashIpWith("203.0.113.9", "secret-b"));
  assert.notEqual(hashIpWith("203.0.113.9", "secret-a"), hashIpWith("203.0.113.10", "secret-a"));
});

test("the stored form is short hex and never contains the address", () => {
  const h = hashIpWith("203.0.113.9", "secret-a");
  assert.match(h, /^[0-9a-f]{16}$/);
  assert.ok(!h.includes("203"));
});
