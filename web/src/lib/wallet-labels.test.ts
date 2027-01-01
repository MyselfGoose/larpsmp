import { test } from "node:test";
import assert from "node:assert/strict";
import { groupLedger, walletDelta, type LedgerRow } from "./wallet-labels.ts";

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

const ledger = (o: Partial<LedgerRow>): LedgerRow => ({
  id: "x", type: "TRANSFER", amount: 0, is_out: false, single: false, balance_before: null, balance_after: null,
  reason: "", counterparty: null, other_party: null, external_ref_id: null, parent_transaction_id: null,
  created_at: "2026-06-01T12:00:00Z", ...o,
});

test("a kill the player was paid for shows once, not once per ledger row", () => {
  // Parent + two payer rows + credit child, all crediting the killer 30 (150 -> 180).
  const killer = { type: "DEATH_PAYMENT", external_ref_id: "death-1", balance_before: 150, balance_after: 180, amount: 30, reason: "Death payment death-1" };
  const entries = groupLedger([
    ledger({ ...killer, id: "child", parent_transaction_id: "parent", counterparty: null }),
    ledger({ ...killer, id: "p1", parent_transaction_id: "parent", counterparty: "vic1", other_party: "vic1" }),
    ledger({ ...killer, id: "p2", parent_transaction_id: "parent", counterparty: "vic2", other_party: "vic2" }),
    ledger({ ...killer, id: "parent" }),
  ]);
  assert.equal(entries.length, 1);
  assert.equal(entries[0]!.delta, 30);
  assert.equal(entries[0]!.balanceAfter, 180);
  assert.equal(entries[0]!.counterparty, "2 players");
});

test("a player who paid for a death sees their own payment once", () => {
  const entries = groupLedger([
    ledger({ id: "mine", type: "DEATH_PAYMENT", external_ref_id: "death-2", is_out: true, balance_before: 100, balance_after: 70, amount: 30, counterparty: "killer", other_party: "killer", parent_transaction_id: "parent" }),
  ]);
  assert.equal(entries.length, 1);
  assert.equal(entries[0]!.delta, -30);
  assert.equal(entries[0]!.counterparty, "killer");
});

test("different deaths and other types stay separate, newest first", () => {
  const entries = groupLedger([
    ledger({ id: "a", type: "DEATH_PAYMENT", external_ref_id: "d1", balance_before: 0, balance_after: 10, created_at: "2026-06-01T10:00:00Z" }),
    ledger({ id: "b", type: "DEATH_PAYMENT", external_ref_id: "d2", balance_before: 10, balance_after: 25, created_at: "2026-06-01T11:00:00Z" }),
    ledger({ id: "c", type: "CAPTURE_REWARD", balance_before: 25, balance_after: 75, created_at: "2026-06-01T12:00:00Z" }),
  ]);
  assert.deepEqual(entries.map((e) => e.id), ["c", "b", "a"]);
  assert.deepEqual(entries.map((e) => e.delta), [50, 15, 10]);
});
