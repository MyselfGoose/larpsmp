import { z } from "zod";
import content from "../content/updates.json" with { type: "json" };

/**
 * Public Updates / patch notes. Content lives in src/content/updates.json (newest entry first) and is
 * validated here at import time, so a malformed entry fails `next build` as well as `npm test`.
 * How to add an entry: documentation/04-development/changelog.md.
 */

/** Display order is the order of this list. `id` is the key used in an entry's `changes`. */
export const CATEGORIES = [
  { id: "features", label: "New features" },
  { id: "gameplay", label: "Gameplay" },
  { id: "economy", label: "Economy and balance" },
  { id: "events", label: "Events" },
  { id: "website", label: "Website" },
  { id: "administration", label: "Administration" },
  { id: "improvements", label: "Improvements" },
  { id: "fixes", label: "Bug fixes" },
  { id: "stability", label: "Performance and stability" },
  { id: "security", label: "Security" },
] as const;

export type CategoryId = (typeof CATEGORIES)[number]["id"];
const CATEGORY_IDS = CATEGORIES.map((c) => c.id) as [CategoryId, ...CategoryId[]];

/** First commit in the repository (UTC). No entry may predate it. */
export const PROJECT_START = "2026-10-02";

const SEMVER = /^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$/;
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

const isoDate = z.string().regex(ISO_DATE, "date must be YYYY-MM-DD").refine((d) => {
  const t = Date.parse(`${d}T00:00:00Z`);
  return Number.isFinite(t) && new Date(t).toISOString().slice(0, 10) === d;
}, "not a real calendar date");

const text = z.string().trim().min(8, "too short to be useful").max(400, "keep notes under 400 characters");

const changes = z
  .partialRecord(z.enum(CATEGORY_IDS), z.array(text).min(1, "a category that is present needs at least one note"))
  .refine((c) => Object.keys(c).length > 0, "an entry needs at least one category of changes");

export const entrySchema = z
  .object({
    version: z.string().regex(SEMVER, "version must be MAJOR.MINOR.PATCH"),
    date: isoDate,
    title: z.string().trim().min(3).max(80),
    summary: z.string().trim().min(20).max(500),
    /**
     * "milestone": a development milestone reconstructed from the project's history; never tagged or
     * released publicly. "release": a real release, which must name its Git tag.
     */
    status: z.enum(["milestone", "release"]),
    tag: z.string().trim().min(1).optional(),
    /** Optional short hash of the last commit the entry covers (added after committing); `npm run changelog:check` verifies `date` against it. */
    throughCommit: z.string().regex(/^[0-9a-f]{7,40}$/, "throughCommit must be a git hash").optional(),
    changes,
  })
  .strict()
  .superRefine((e, ctx) => {
    if (e.status === "release" && !e.tag) ctx.addIssue({ code: "custom", path: ["tag"], message: "a release must name its Git tag" });
    if (e.status === "milestone" && e.tag) ctx.addIssue({ code: "custom", path: ["tag"], message: "a milestone has no tag; set status to release once one exists" });
  });

const eraSchema = z.object({ major: z.number().int().min(0), title: z.string().trim().min(3).max(80), summary: z.string().trim().min(20).max(400) }).strict();

const fileSchema = z.object({ eras: z.array(eraSchema).min(1), entries: z.array(entrySchema).min(1) }).strict();

export type UpdateEntry = z.infer<typeof entrySchema>;
export type Era = z.infer<typeof eraSchema>;
export type Changelog = { eras: Era[]; entries: UpdateEntry[] };

function cmp(a: string, b: string): number {
  const pa = a.split(".").map(Number);
  const pb = b.split(".").map(Number);
  for (let i = 0; i < 3; i++) if (pa[i] !== pb[i]) return pa[i]! - pb[i]!;
  return 0;
}

/** Version from an entry's `version`: the major number. */
export const majorOf = (version: string): number => Number(version.split(".")[0]);

/** Stable anchor for an entry, e.g. `v2.3.0` (linked as /updates#v2.3.0). */
export const anchorOf = (version: string): string => `v${version}`;

/**
 * Validates the whole file and returns it newest-first. Throws one error listing every problem:
 * malformed entries, duplicate versions, wrong order, future dates and missing eras.
 * `today` is injectable for tests (YYYY-MM-DD, UTC).
 */
export function parseChangelog(raw: unknown, today: string = new Date().toISOString().slice(0, 10)): Changelog {
  const parsed = fileSchema.safeParse(raw);
  if (!parsed.success) {
    throw new Error("Invalid changelog:\n" + parsed.error.issues.map((i) => `  ${i.path.join(".") || "(root)"}: ${i.message}`).join("\n"));
  }
  const { eras, entries } = parsed.data;
  const problems: string[] = [];
  const seen = new Set<string>();
  const majors = new Set(eras.map((e) => e.major));
  if (majors.size !== eras.length) problems.push("eras: duplicate major number");
  entries.forEach((e, i) => {
    const at = `entries[${i}] (${e.version})`;
    if (seen.has(e.version)) problems.push(`${at}: duplicate version`);
    seen.add(e.version);
    if (!majors.has(majorOf(e.version))) problems.push(`${at}: no era defined for major ${majorOf(e.version)}`);
    if (e.date < PROJECT_START) problems.push(`${at}: ${e.date} is before the project started (${PROJECT_START})`);
    if (e.date > today) problems.push(`${at}: ${e.date} is in the future`);
    const next = entries[i + 1];
    if (next) {
      if (cmp(e.version, next.version) <= 0) problems.push(`${at}: versions must strictly decrease (newest first); ${next.version} follows`);
      if (e.date < next.date) problems.push(`${at}: dated ${e.date}, earlier than the older entry ${next.version} (${next.date})`);
    }
  });
  for (let i = 1; i < eras.length; i++) if (eras[i - 1]!.major <= eras[i]!.major) problems.push("eras: list the newest era (highest major) first");
  if (problems.length) throw new Error("Invalid changelog:\n" + problems.map((p) => `  ${p}`).join("\n"));
  return { eras, entries };
}

export const CHANGELOG: Changelog = parseChangelog(content);

export interface EraGroup { era: Era; entries: UpdateEntry[] }

/** Entries grouped under their era, newest first. */
export function groupByEra(log: Changelog = CHANGELOG): EraGroup[] {
  return log.eras.map((era) => ({ era, entries: log.entries.filter((e) => majorOf(e.version) === era.major) })).filter((g) => g.entries.length > 0);
}

/** Non-empty categories of an entry in display order. */
export function categoriesOf(entry: UpdateEntry): { id: CategoryId; label: string; notes: string[] }[] {
  return CATEGORIES.flatMap((c) => {
    const notes = entry.changes[c.id];
    return notes && notes.length ? [{ id: c.id, label: c.label, notes }] : [];
  });
}

/** "31 December 2026" from a YYYY-MM-DD string, independent of the viewer's time zone. */
export function formatUpdateDate(date: string): string {
  return new Intl.DateTimeFormat("en-GB", { day: "numeric", month: "long", year: "numeric", timeZone: "UTC" }).format(new Date(`${date}T00:00:00Z`));
}

/** "31 Dec 2026", for dense rows. */
export function formatUpdateDateShort(date: string): string {
  return new Intl.DateTimeFormat("en-GB", { day: "numeric", month: "short", year: "numeric", timeZone: "UTC" }).format(new Date(`${date}T00:00:00Z`));
}
