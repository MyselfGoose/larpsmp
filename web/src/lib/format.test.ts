import { strict as assert } from "node:assert";
import { test } from "node:test";
import {
  activityLabel,
  formatMoney,
  formatRank,
  formatTier,
  ordinal,
  playerHref,
  rowStanding,
  standingLine,
  teamColor,
  teamHref,
  timeAgo,
} from "./format.ts";

test("formatMoney adds thousands separators and a dollar sign", () => {
  assert.equal(formatMoney(0), "$0");
  assert.equal(formatMoney(500), "$500");
  assert.equal(formatMoney(1234), "$1,234");
  assert.equal(formatMoney(1000000), "$1,000,000");
});

test("formatMoney truncates fractional input and keeps a leading sign", () => {
  assert.equal(formatMoney(1234.9), "$1,234");
  assert.equal(formatMoney(-50), "-$50");
});

test("formatRank prefixes a hash", () => {
  assert.equal(formatRank(1), "#1");
  assert.equal(formatRank(12), "#12");
});

test("ordinal handles the teens and the ones correctly", () => {
  assert.equal(ordinal(1), "1st");
  assert.equal(ordinal(2), "2nd");
  assert.equal(ordinal(3), "3rd");
  assert.equal(ordinal(4), "4th");
  assert.equal(ordinal(11), "11th");
  assert.equal(ordinal(12), "12th");
  assert.equal(ordinal(13), "13th");
  assert.equal(ordinal(21), "21st");
  assert.equal(ordinal(22), "22nd");
});

test("teamColor maps Minecraft colour names and safe hex, never arbitrary CSS", () => {
  assert.equal(teamColor("red"), "#EA5A42");
  assert.equal(teamColor("Blue"), "#7D93FF");
  assert.equal(teamColor("#5555FF"), "#7D93FF");
  assert.equal(teamColor("#123abc"), "#123ABC");
  assert.equal(teamColor(null), "#A7ADA3");
  assert.equal(teamColor("#fff"), "#A7ADA3");
  assert.equal(teamColor("#000; background:url(x)"), "#A7ADA3");
});

test("formatTier labels or dashes", () => {
  assert.equal(formatTier(1), "Tier 1");
  assert.equal(formatTier(null), "—");
  assert.equal(formatTier(undefined), "—");
});

test("timeAgo buckets by magnitude", () => {
  const now = new Date("2026-01-01T12:00:00Z");
  assert.equal(timeAgo(new Date("2026-01-01T11:59:30Z"), now), "just now");
  assert.equal(timeAgo(new Date("2026-01-01T11:57:00Z"), now), "3m ago");
  assert.equal(timeAgo(new Date("2026-01-01T10:00:00Z"), now), "2h ago");
  assert.equal(timeAgo(new Date("2025-12-27T12:00:00Z"), now), "5d ago");
});

test("activityLabel maps known types and title-cases unknowns", () => {
  assert.equal(activityLabel("TRANSFER"), "Payment");
  assert.equal(activityLabel("CAPTURE_REWARD"), "Capture reward");
  assert.equal(activityLabel("SOME_NEW_TYPE"), "Some New Type");
});

test("hrefs encode special characters", () => {
  assert.equal(teamHref("blue", "id-1"), "/teams/blue");
  assert.equal(teamHref(null, "id-1"), "/teams/id-1");
  assert.equal(playerHref("A b/c"), "/players/A%20b%2Fc");
});

test("standing lines: a real lead, a tie at the top, and trailing teams", () => {
  assert.equal(standingLine({ rank: 1, wealth: 1240, runnerUp: 1130, gapToLeader: 0, tiedAtTop: false }), "Leads by $110");
  assert.equal(standingLine({ rank: 1, wealth: 0, runnerUp: 0, gapToLeader: 0, tiedAtTop: true }), "Tied for the lead");
  assert.equal(standingLine({ rank: 1, wealth: 500, runnerUp: 500, gapToLeader: 0, tiedAtTop: false }), "Tied for the lead");
  assert.equal(standingLine({ rank: 1, wealth: 500, runnerUp: null, gapToLeader: 0, tiedAtTop: false }), "Leads");
  assert.equal(standingLine({ rank: 2, wealth: 1130, runnerUp: 980, gapToLeader: 110, tiedAtTop: false }), "$110 behind");
  assert.equal(standingLine({ rank: 2, wealth: 0, runnerUp: 0, gapToLeader: 0, tiedAtTop: true }), "Tied for the lead");
});

test("row standing", () => {
  assert.equal(rowStanding(0, false), "Leader");
  assert.equal(rowStanding(0, true), "Tied for the lead");
  assert.equal(rowStanding(260, false), "$260 behind");
  assert.equal(rowStanding(null, false), "Leader");
});
