import { strict as assert } from "node:assert";
import { describe, it } from "node:test";
import { readFileSync } from "node:fs";
import { join, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { CATEGORIES, CHANGELOG, PROJECT_START, anchorOf, categoriesOf, formatUpdateDate, groupByEra, parseChangelog } from "./updates.ts";

const here = dirname(fileURLToPath(import.meta.url));
const TODAY = "2099-01-01"; // the real file must already be valid "today"; fixtures use a fixed clock

const entry = (version: string, date: string, extra: Record<string, unknown> = {}) => ({
  version,
  date,
  title: `Title for ${version}`,
  summary: "A summary that is comfortably long enough to pass the length check.",
  status: "milestone",
  changes: { features: ["Something players can notice in game."] },
  ...extra,
});
const file = (entries: unknown[], majors = [1, 0]) => ({
  eras: majors.map((m) => ({ major: m, title: `Era ${m}`, summary: "An era summary that is long enough to be valid." })),
  entries,
});

describe("changelog content", () => {
  it("the published file is valid and newest first", () => {
    assert.ok(CHANGELOG.entries.length > 0);
    const first = CHANGELOG.entries[0]!;
    const last = CHANGELOG.entries.at(-1)!;
    assert.ok(first.date >= last.date);
    assert.ok(last.date >= PROJECT_START);
  });

  it("every version, anchor and (when set) commit is unique", () => {
    const versions = CHANGELOG.entries.map((e) => e.version);
    assert.equal(new Set(versions).size, versions.length);
    assert.equal(new Set(versions.map(anchorOf)).size, versions.length);
    const commits = CHANGELOG.entries.flatMap((e) => (e.throughCommit ? [e.throughCommit] : []));
    assert.equal(new Set(commits).size, commits.length);
  });

  it("groups under eras without losing an entry", () => {
    assert.equal(groupByEra().flatMap((g) => g.entries).length, CHANGELOG.entries.length);
  });

  it("lists only known categories, in display order, without empty ones", () => {
    for (const e of CHANGELOG.entries) {
      const ids = categoriesOf(e).map((c) => c.id);
      assert.ok(ids.length > 0, `${e.version} has no notes`);
      assert.deepEqual(ids, CATEGORIES.map((c) => c.id).filter((id) => ids.includes(id)));
    }
  });

  it("does not expose private or internal details", () => {
    const text = readFileSync(join(here, "../content/updates.json"), "utf-8");
    const banned: [string, RegExp][] = [
      ["email address", /[\w.+-]+@[\w-]+\.[\w.]+/],
      ["github handle or url", /github\.com|MyselfGoose/i],
      ["session link", /claude\.ai|Claude-Session/i],
      ["issue or pull request number", /(^|[^\w])#\d+\b/],
      ["environment variable", /\b[A-Z][A-Z0-9]+_[A-Z0-9_]{2,}\b/],
      ["fixture or host account", /\b(ana|rex|tom|sol|auctionhost)\b/i],
      ["secret material", /password_hash|api[_ -]?key|\btoken\b|pepper|\.env\b/i],
      ["audit register id", /\b(?:B|H|M|L|S)\d{1,2}\b/],
    ];
    for (const [what, re] of banned) assert.ok(!re.test(text), `changelog text looks like it contains a ${what}: ${re}`);
  });

  it("formats dates independent of the time zone", () => {
    assert.equal(formatUpdateDate("2026-12-31"), "31 December 2026");
    assert.equal(formatUpdateDate("2027-01-01"), "1 January 2027");
  });
});

describe("changelog validation", () => {
  it("accepts a well-formed file", () => {
    const log = parseChangelog(file([entry("1.1.0", "2026-12-29"), entry("1.0.0", "2026-11-30"), entry("0.1.0", "2026-10-08")]), TODAY);
    assert.equal(log.entries.length, 3);
  });

  it("rejects malformed entries", () => {
    const bad = (e: Record<string, unknown>) => assert.throws(() => parseChangelog(file([e]), TODAY), /Invalid changelog/);
    bad(entry("1.1", "2026-12-29"));
    bad(entry("1.1.0", "29-12-2026"));
    bad(entry("1.1.0", "2026-02-31"));
    bad(entry("1.1.0", "2026-12-29", { title: "" }));
    bad(entry("1.1.0", "2026-12-29", { changes: {} }));
    bad(entry("1.1.0", "2026-12-29", { changes: { features: [] } }));
    bad(entry("1.1.0", "2026-12-29", { changes: { nonsense: ["Unknown category here."] } }));
    bad(entry("1.1.0", "2026-12-29", { status: "shipped" }));
    bad(entry("1.1.0", "2026-12-29", { extra: true }));
    bad(entry("1.1.0", "2026-12-29", { throughCommit: "not a hash" }));
  });

  it("rejects duplicate versions", () => {
    assert.throws(() => parseChangelog(file([entry("1.0.0", "2026-11-30"), entry("1.0.0", "2026-11-30")]), TODAY), /duplicate version/);
  });

  it("rejects wrong version or date order", () => {
    assert.throws(() => parseChangelog(file([entry("1.0.0", "2026-11-30"), entry("1.1.0", "2026-12-29")]), TODAY), /strictly decrease/);
    assert.throws(() => parseChangelog(file([entry("1.1.0", "2026-11-01"), entry("1.0.0", "2026-11-30")]), TODAY), /earlier than the older entry/);
  });

  it("allows several versions on one day", () => {
    assert.doesNotThrow(() => parseChangelog(file([entry("1.2.0", "2026-12-29"), entry("1.1.0", "2026-12-29")]), TODAY));
  });

  it("rejects dates outside the project's life", () => {
    assert.throws(() => parseChangelog(file([entry("1.0.0", "2026-09-30")]), TODAY), /before the project started/);
    assert.throws(() => parseChangelog(file([entry("1.0.0", "2030-01-01")]), "2027-01-02"), /in the future/);
  });

  it("requires an era for every major version", () => {
    assert.throws(() => parseChangelog(file([entry("3.0.0", "2026-12-29")]), TODAY), /no era defined/);
  });

  it("ties a tag to release status", () => {
    assert.throws(() => parseChangelog(file([entry("1.0.0", "2026-11-30", { status: "release" })]), TODAY), /must name its Git tag/);
    assert.throws(() => parseChangelog(file([entry("1.0.0", "2026-11-30", { tag: "v1.0.0" })]), TODAY), /has no tag/);
    assert.doesNotThrow(() => parseChangelog(file([entry("1.0.0", "2026-11-30", { status: "release", tag: "v1.0.0" })]), TODAY));
  });
});
