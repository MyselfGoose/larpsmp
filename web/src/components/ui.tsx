import Link from "next/link";
import { formatMoney, teamHref, teamInk } from "@/lib/format";
import { ReloadButton } from "./ReloadButton";

/** Team swatch + name, linking to the team page when identifiers are present. */
export function TeamName({ name, color, slug, id, link = true }: { name: string | null; color: string | null; slug?: string | null; id?: string | null; link?: boolean }) {
  if (!name) return <span className="muted">No team</span>;
  const inner = (
    <span className="team-name">
      <span className="swatch" style={{ background: teamInk(color) }} aria-hidden="true" />
      {name}
    </span>
  );
  return link && id ? <Link href={teamHref(slug, id)}>{inner}</Link> : inner;
}
/** @deprecated alias kept for older pages. */
export const TeamChip = TeamName;

/** Money, or a plain "Hidden" when visibility rules keep it private. */
export function Money({ value, plain = false }: { value: number | null; plain?: boolean }) {
  if (value == null) return <span className="muted">Hidden</span>;
  return <span className={plain ? "money money--plain" : "money"}>{formatMoney(value)}</span>;
}

export function PageHead({ title, sub, crumbs, children }: { title: string; sub?: React.ReactNode; crumbs?: React.ReactNode; children?: React.ReactNode }) {
  return (
    <div className="page-head">
      <div>
        {crumbs ? <div className="crumbs">{crumbs}</div> : null}
        <h1 className="page-title">{title}</h1>
        {sub ? <p className="page-sub">{sub}</p> : null}
      </div>
      {children}
    </div>
  );
}

export function Section({ title, link, children, id }: { title: string; link?: { href: string; label: string }; children: React.ReactNode; id?: string }) {
  const hid = id ?? `s-${title.toLowerCase().replace(/[^a-z0-9]+/g, "-")}`;
  return (
    <section className="section" aria-labelledby={hid}>
      <div className="section__head">
        <h2 className="section__title" id={hid}>{title}</h2>
        {link ? <Link className="section__link" href={link.href}>{link.label}</Link> : null}
      </div>
      {children}
    </section>
  );
}

/** Designed empty state: what will appear and when. */
export function EmptyState({ title, children }: { title: string; children?: React.ReactNode }) {
  return (
    <div className="notice">
      <h3>{title}</h3>
      {children ? <p>{children}</p> : null}
    </div>
  );
}

/** Designed error state with a retry; no technical detail. */
export function ErrorState({
  title = "Standings are unavailable",
  children = "The site couldn’t reach the competition database. This usually clears up on its own.",
}: { title?: string; children?: React.ReactNode }) {
  return (
    <div className="notice notice--error" role="alert">
      <h3>{title}</h3>
      <p>{children}</p>
      <ReloadButton />
    </div>
  );
}
