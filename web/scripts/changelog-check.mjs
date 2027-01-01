// Verifies each changelog entry's `date` against Git: the UTC author date of its `throughCommit`,
// and that the commit is part of the current history. Dev tool: `npm run changelog:check`.
// (The structure, ordering and content rules are enforced by src/lib/updates.ts at build and in `npm test`.)
import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";

const { entries } = JSON.parse(readFileSync(new URL("../src/content/updates.json", import.meta.url), "utf-8"));
const git = (...args) => execFileSync("git", args, { encoding: "utf-8", env: { ...process.env, TZ: "UTC" } }).trim();

let bad = 0;
for (const e of entries) {
  if (!e.throughCommit) { console.log(`skip  ${e.version}  (no throughCommit)`); continue; }
  try {
    git("merge-base", "--is-ancestor", e.throughCommit, "HEAD");
    const actual = git("show", "-s", "--format=%ad", "--date=format-local:%Y-%m-%d", e.throughCommit);
    const ok = actual === e.date;
    if (!ok) bad++;
    console.log(`${ok ? "ok   " : "FAIL "} ${e.version.padEnd(7)} ${e.date}  ${e.throughCommit}${ok ? "" : `  (commit is dated ${actual} UTC)`}`);
  } catch {
    bad++;
    console.log(`FAIL  ${e.version.padEnd(7)} ${e.throughCommit} is not in this repository's history`);
  }
}
process.exit(bad ? 1 : 0);
