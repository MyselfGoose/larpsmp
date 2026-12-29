import Link from "next/link";
import { formatRank, teamColor, teamHref } from "@/lib/format";
import { ReloadButton } from "./ReloadButton";

/** Rank badge; medals the top three by class, always shows the numeric rank (no color-only cues). */
export function RankBadge({ rank }: { rank: number }) {
  const medal = rank === 1 ? "r1" : rank === 2 ? "r2" : rank === 3 ? "r3" : "";
  return (
    <span className={`rank ${medal}`} aria-label={`Rank ${rank}`}>
      {formatRank(rank)}
    </span>
  );
}

/** Team color dot + name, linking to the team page when identifiers are present. */
export function TeamChip({
  name,
  color,
  slug,
  id,
  link = true,
}: {
  name: string | null;
  color: string | null;
  slug?: string | null;
  id?: string | null;
  link?: boolean;
}) {
  if (!name) {
    return <span className="sub">No team</span>;
  }
  const inner = (
    <span className="team-chip">
      <span
        className="team-dot"
        style={{ background: teamColor(color) }}
        aria-hidden="true"
      />
      {name}
    </span>
  );
  if (link && id) {
    return <Link href={teamHref(slug, id)}>{inner}</Link>;
  }
  return inner;
}

/** Designed empty state (never a blank page). */
export function EmptyState({ title, children }: { title: string; children?: React.ReactNode }) {
  return (
    <div className="notice">
      <h3>{title}</h3>
      {children ? <p>{children}</p> : null}
    </div>
  );
}

/** Designed error state with a retry affordance; shows no technical detail (WEB-F §C/§G). */
export function ErrorState({
  title = "Standings are unavailable",
  children = "We couldn’t reach the competition database. This usually clears up on its own.",
}: {
  title?: string;
  children?: React.ReactNode;
}) {
  return (
    <div className="notice error" role="alert">
      <h3>{title}</h3>
      <p>{children}</p>
      <ReloadButton />
    </div>
  );
}
