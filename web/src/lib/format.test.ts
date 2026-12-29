import { strict as assert } from "node:assert";
import { test } from "node:test";
import {
  activityLabel,
  formatMoney,
  formatRank,
  formatTier,
  ordinal,
  playerHref,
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

test("teamColor accepts known accents and any #RRGGBB, else neutral", () => {
  assert.equal(teamColor("#5555FF"), "#5555FF");
  assert.equal(teamColor("#ff5555"), "#FF5555");
  assert.equal(teamColor("#123abc"), "#123ABC");
  assert.equal(teamColor("red"), "var(--accent-neutral)");
  assert.equal(teamColor(null), "var(--accent-neutral)");
  assert.equal(teamColor("#fff"), "var(--accent-neutral)");
  // Must never let arbitrary CSS through.
  assert.equal(teamColor("#000; background:url(x)"), "var(--accent-neutral)");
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
