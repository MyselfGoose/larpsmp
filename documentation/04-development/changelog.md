# Public updates and patch notes

The public page `/updates` is the official development history of LarpSMP. Its content is one reviewed file, written by hand; nothing is generated from Git commit messages.

| Piece | File |
|---|---|
| Content (the only file you edit to publish) | `web/src/content/updates.json` |
| Schema, ordering rules, helpers | `web/src/lib/updates.ts` |
| Validation tests | `web/src/lib/updates.test.ts` |
| Date check against Git | `web/scripts/changelog-check.mjs` (`npm run changelog:check`) |
| Page and components | `web/src/app/updates/`, `web/src/components/updates/` |

## When to add an entry

Add one when a change lands that a player, spectator or admin would notice: a feature, a rule or balance change, a fix that altered behaviour, a change to what the website shows or to how admins run the event. Do not add entries for refactors, tests, documentation, tooling or dependency bumps unless they change what people experience. Several small fixes become one entry; one entry is a meaningful stage of development, not a commit.

Write it in the same change, or in the next commit, and have the entry reviewed with the code. A development session that ships user-visible work and leaves the changelog untouched is unfinished.

## Versioning

Semantic-Versioning-inspired, and the first three numbers are the public labels.

- **Major:** substantial product evolution. 2.0 is "LarpSMP 2.0", the project's own name for the web platform; 1.0 is the core competition (the four in-game days, hardened); 0.x is the build-up.
- **Minor:** a meaningful addition or rule change.
- **Patch:** fixes and refinements that add nothing new.

History before this system existed was reconstructed from Git (0.1.0 to 2.3.0). Those entries have `"status": "milestone"`: they are dated development milestones, never tagged and never released publicly. Only an entry whose work is really tagged in Git is a `"release"`, and it must name the tag. Do not imply that a milestone was publicly released.

From 2.4.0, the plugin (`build.gradle.kts`, which also feeds `plugin.yml`) and `web/package.json` (with `web/package-lock.json`) declare the version of the newest entry. When the user approves a new entry's version, bump all three in the same change. Creating Git tags is still a separate decision.

## Dates

`date` is the UTC day the work was finished (the UTC author date of its last commit). Several milestones can share a day. Never invent or round a date.

`throughCommit` (short hash of that last commit) is **optional and added afterwards**: the hash of the commit that contains an entry does not exist until you commit, so a new entry omits it and the check skips it. Backfill it in a later commit if you want the date audited; the reconstructed history entries all have one. `npm run changelog:check` (in `web/`) verifies every entry that has one.

## Entry format

Newest entry first in `entries`. Every field is validated when the page module loads, so a malformed file fails `npm test` and `next build`.

```json
{
  "version": "2.4.0",
  "date": "2027-01-15",
  "title": "Short, plain title",
  "summary": "One or two sentences on what this update means for someone using LarpSMP.",
  "status": "milestone",
  "changes": {
    "gameplay": ["One sentence per change, in plain words."],
    "fixes": ["Only categories that apply are included."]
  }
}
```

- `version`: `MAJOR.MINOR.PATCH`, strictly higher than the entry below it. The anchor is `/updates#v2.4.0`.
- `status`: `milestone` or `release`; `release` requires `"tag": "<git tag>"`.
- `throughCommit` is optional (see Dates).
- Categories, shown in this order: `features`, `gameplay`, `economy`, `events`, `website`, `administration`, `improvements`, `fixes`, `stability`, `security`. Omit any that have nothing to say; empty lists are rejected.
- A new major version needs an entry in `eras` (newest era first). Older entries keep their era.

## Writing the notes

- Describe what changed for someone using LarpSMP, not how the code changed. Say why it matters when it is not obvious.
- One change, one sentence. Under 400 characters each. Do not repeat a feature across versions; if a later version changes a rule players felt, say so in the later entry.
- Never paste commit messages. Never claim something earlier than it was completed.
- Not for the public page: credentials, environment variable names, account names, emails, issue or PR numbers, internal audit ids, exact rate-limit or threshold values, coordinates, vulnerability details. Describe security work generically ("attempts are limited per account"). `npm test` rejects several of these patterns, but it cannot judge the rest.

## Checklist

1. Edit `web/src/content/updates.json`.
2. In `web/`: `npm test`, `npm run typecheck`, `npm run lint`.
3. Open `/updates` (and `/updates#v<version>`) in a browser at 390 and 1280 px.
4. Commit the entry with the change it describes.
