import test from "node:test";
import assert from "node:assert/strict";
import { commandLabel } from "./command-label.ts";

test("known groups get a readable name", () => {
  assert.equal(commandLabel("killmoney.global"), "Kill money: global");
  assert.equal(commandLabel("acehunt.ace_clear"), "Ace Hunt: ace clear");
  assert.equal(commandLabel("captain.auction_rep"), "Captain: auction rep");
});
test("unknown groups and bare types degrade gracefully", () => {
  assert.equal(commandLabel("mystery.do_it"), "Mystery: do it");
  assert.equal(commandLabel("solo"), "Solo");
});
