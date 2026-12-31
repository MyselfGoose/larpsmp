import { test } from "node:test";
import assert from "node:assert/strict";
import { walletDelta } from "./wallet-labels.ts";

const row = (o: Partial<Parameters<typeof walletDelta>[0]>) => ({ type: "TRANSFER", amount: 50, is_out: false, single: false, balance_before: null, balance_after: null, ...o });

test("recorded balances decide the sign", () => {
  assert.equal(walletDelta(row({ type: "SET", single: true, is_out: true, balance_before: 430, balance_after: 250 })), -180);
  assert.equal(walletDelta(row({ type: "STARTING_BALANCE", single: true, is_out: true, balance_before: 0, balance_after: 200, amount: 200 })), 200);
});

test("single-wallet rows without balances are signed by type, not by side", () => {
  assert.equal(walletDelta(row({ type: "STARTING_BALANCE", single: true, is_out: true, amount: 200 })), 200);
  assert.equal(walletDelta(row({ type: "ADD", single: true, is_out: true })), 50);
  assert.equal(walletDelta(row({ type: "REMOVE", single: true, is_out: true })), -50);
  assert.equal(walletDelta(row({ type: "SET", single: true, is_out: true })), 0);
});

test("two-sided rows use the side", () => {
  assert.equal(walletDelta(row({ is_out: true })), -50);
  assert.equal(walletDelta(row({ is_out: false })), 50);
});
