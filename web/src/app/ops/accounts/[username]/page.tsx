import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { CommandForm } from "@/components/CommandForm";
import { CommandLog } from "@/components/ops/CommandLog";
import { OpsHead } from "@/components/ops/OpsHead";
import { requireCapability } from "@/lib/dal";
import { formatMoney, formatWhen, teamInk } from "@/lib/format";
import { getAccountDetail, listTeams } from "@/lib/private/ops";
import { competitionZone } from "@/lib/zone";
import { describeBrowser } from "@/lib/ua";
import { walletLabel } from "@/lib/wallet-labels";

export const dynamic = "force-dynamic";

/** A malformed %-sequence is just an unknown player, not a server error. */
function safeDecode(value: string): string {
  try { return decodeURIComponent(value); } catch { return ""; }
}

export async function generateMetadata({ params }: { params: Promise<{ username: string }> }): Promise<Metadata> {
  return { title: `${safeDecode((await params).username)} — Ops` };
}

/** "Chrome on Linux × 3": one line per kind of browser, not one per session. */
function groupSessions(sessions: { ua: string | null; createdAt: Date; lastSeenAt: Date | null }[]) {
  const groups = new Map<string, { label: string; count: number; last: Date }>();
  for (const s of sessions) {
    const label = describeBrowser(s.ua);
    const at = s.lastSeenAt ?? s.createdAt;
    const g = groups.get(label);
    if (g) { g.count += 1; if (at > g.last) g.last = at; } else groups.set(label, { label, count: 1, last: at });
  }
  return [...groups.values()];
}

export default async function AccountDetailPage({ params }: { params: Promise<{ username: string }> }) {
  const session = await requireCapability("admin");
  const { username } = await params;
  const [detail, teams, zone] = await Promise.all([getAccountDetail(safeDecode(username)), listTeams(), competitionZone()]);
  if (!detail) notFound();
  const a = detail.account;
  const fixed = { player: { value: a.username } };
  const rv = `/ops/accounts/${encodeURIComponent(a.username)}`;
  const teamOpts = teams.map((t) => ({ value: t.slug, label: t.name }));
  const role = a.participation === "COMPETITOR" ? "Competitor" : a.participation === "SPECTATOR" ? "Spectator" : "No role yet";
  const share = detail.teamWealth && detail.teamWealth > 0 && a.participation === "COMPETITOR" ? Math.round((a.balance / detail.teamWealth) * 100) : null;
  const when = (d: Date | null) => (d ? formatWhen(d, zone) : "Never");
  const self = a.username.toLowerCase() === session.username.toLowerCase();

  return (
    <>
      <p style={{ margin: "0 0 8px" }}><Link href="/ops/accounts">← All accounts</Link></p>
      <OpsHead title={a.username}>
        {role}
        {a.teamName ? <> · <span className="team-name"><span className="swatch" style={{ background: teamInk(a.teamColor) }} aria-hidden="true" />{a.teamName}</span>{a.isCaptain ? " captain" : ""}</> : " · no team"}
        {a.tier != null ? ` · tier ${a.tier}` : ""}
        {self ? " · this is you" : ""}
      </OpsHead>
      <div className="badges" style={{ margin: "-4px 0 20px" }}>
        {a.isOperator ? <span className="badge badge--foil">Server operator</span> : a.isAdmin ? <span className="badge badge--foil">Admin</span> : null}
        {a.isHidden ? <span className="badge">Balance hidden</span> : null}
        {!a.emailVerified ? <span className="badge">Email unverified</span> : null}
      </div>

      <div className="grid grid--3" style={{ alignItems: "start" }}>
        <section className="panel">
          <div className="panel__title">Money</div>
          <p className="stat-big">{a.participation === "COMPETITOR" ? formatMoney(a.balance) : <span className="muted">Holds no money</span>}</p>
          <dl className="kv">
            {share != null ? <div><dt>Share of team</dt><dd>{share}% of {formatMoney(detail.teamWealth ?? 0)}</dd></div> : null}
            <div><dt>Kills / deaths</dt><dd>{detail.kills} / {detail.deaths}</dd></div>
          </dl>
          {a.participation === "COMPETITOR" ? <p style={{ marginTop: 12 }}><Link className="button" href={`/ops/economy?player=${encodeURIComponent(a.username)}`}>Give, take or set balance</Link></p> : null}
        </section>
        <section className="panel">
          <div className="panel__title">Account</div>
          <dl className="kv">
            <div><dt>Created</dt><dd>{when(detail.createdAt)}</dd></div>
            <div><dt>Last web login</dt><dd>{when(detail.lastLoginAt)}</dd></div>
            <div><dt>Minecraft</dt><dd>{detail.identities.length === 0 ? <span className="muted">Not linked</span> : detail.identities.map((i) => (
              <span key={i.uuid} style={{ display: "block" }}>{i.name ?? "unknown name"} <span className="muted">seen {i.lastSeenAt ? formatWhen(i.lastSeenAt, zone) : "never"}</span></span>
            ))}</dd></div>
          </dl>
        </section>
        <section className="panel">
          <div className="panel__title">Signed-in browsers</div>
          {detail.sessions.length === 0 ? <p className="muted">None right now.</p> : (
            <ul className="plain-list">
              {groupSessions(detail.sessions).map((g) => <li key={g.label}>{g.label}{g.count > 1 ? ` × ${g.count}` : ""} <span className="muted">· last active {when(g.last)}</span></li>)}
            </ul>
          )}
        </section>
      </div>

      <h2 className="section__title" style={{ margin: "32px 0 12px" }}>Manage {a.username}</h2>
      <div className="grid grid--2">
        <CommandForm type="role.set" title="Role" description="Competitors hold money and count toward team wealth; spectators don’t." submitLabel="Set role" confirm="Changing a role changes team wealth and what this player can do." revalidate={rv}
          fields={{ ...fixed, role: { options: [{ value: "competitor", label: "Competitor" }, { value: "spectator", label: "Spectator" }], selected: a.participation?.toLowerCase() }, }} />
        <CommandForm type="team.assign" title={a.teamName ? `Team (now ${a.teamName})` : "Team"} description="Moving a competitor moves their money into the new team’s total." submitLabel="Move to team" revalidate={rv}
          fields={{ ...fixed, team: { options: teamOpts, selected: a.teamSlug ?? undefined } }} />
        <CommandForm type="tier.set" title="Tier" description="Tier sets the kill reward this player is worth." submitLabel="Set tier" revalidate={rv} fields={{ ...fixed, tier: { defaultValue: a.tier == null ? undefined : String(a.tier) } }} />
        <CommandForm type="visibility.player" title="Balance visibility" description="Hide this player’s balance from the public board and sidebar." submitLabel="Apply" revalidate={rv}
          fields={{ ...fixed, state: { options: [{ value: "show", label: "Show" }, { value: "hide", label: "Hide" }], selected: a.isHidden ? "hide" : "show" } }} />
        {a.teamSlug && a.participation === "COMPETITOR" && !a.isCaptain ? (
          <CommandForm type="captain.set" title="Captain" description={`Make ${a.username} captain of ${a.teamName}, replacing the current captain.`} submitLabel="Make captain" revalidate={rv} confirm="The current captain loses the role."
            fields={{ team: { value: a.teamSlug }, player: { value: a.username } }} />
        ) : null}
        {a.isCaptain && a.teamSlug ? (
          <CommandForm type="captain.clear" title="Captain" description={`${a.username} is captain of ${a.teamName}.`} submitLabel="Clear captain" revalidate={rv} danger confirm="The team will have no captain until you set one."
            fields={{ team: { value: a.teamSlug } }} />
        ) : null}
        <CommandForm type="auth.sessions.revoke" title="Sign out everywhere" description="Ends their web sessions and in-game remember-me logins, and kicks them if online." submitLabel="Sign out" revalidate={rv} danger confirm="Every login for this player ends now." fields={fixed} />
        {a.teamSlug ? <CommandForm type="team.unassign" title="Remove from team" submitLabel="Remove" revalidate={rv} danger confirm="The player leaves their team; their money leaves the team’s total." fields={fixed} /> : null}
        {a.tier != null ? <CommandForm type="tier.clear" title="Clear tier" submitLabel="Clear tier" revalidate={rv} confirm="The player will have no tier until you set one again." fields={fixed} /> : null}
        {a.participation ? <CommandForm type="role.clear" title="Clear role" submitLabel="Clear role" revalidate={rv} danger confirm="The player stops being a competitor or spectator." fields={fixed} /> : null}
      </div>
      <p className="muted" style={{ marginTop: 12 }}>
        Administrator rights are managed on the <Link href="/ops/admins">Administrators</Link> page. Accounts are never deleted: history and the ledger depend on them. To lock someone out, clear their role and sign them out.
      </p>

      <h2 className="section__title" style={{ margin: "32px 0 12px" }}>Recent ledger</h2>
      <div className="table-wrap" tabIndex={0}>
        <table className="data-table">
          <thead><tr><th scope="col">When</th><th scope="col">What</th><th scope="col" className="num">Change</th><th scope="col" className="num">Balance after</th><th scope="col">Note</th></tr></thead>
          <tbody>
            {detail.ledger.length === 0 ? <tr><td className="empty" colSpan={5}>No money has moved for this player.</td></tr> : detail.ledger.map((l) => (
              <tr key={l.id}>
                <td>{formatWhen(new Date(l.createdAt), zone)}</td>
                <td>{walletLabel(l.type)}{l.counterparty ? <span className="row__sub">{l.delta < 0 ? "to" : "from"} {l.counterparty}</span> : null}</td>
                <td className="num">{l.delta === 0 ? "—" : `${l.delta > 0 ? "+" : "−"}${formatMoney(Math.abs(l.delta))}`}</td>
                <td className="num">{l.balanceAfter == null ? "—" : formatMoney(l.balanceAfter)}</td>
                <td>{l.reason || <span className="muted">—</span>}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <h2 className="section__title" style={{ margin: "32px 0 12px" }}>Recent admin actions on {a.username}</h2>
      <CommandLog rows={detail.commands} zone={zone} empty="No website actions have targeted this player yet." />
      <p style={{ marginTop: 12 }}><Link className="button" href={`/ops/audit?actor=${encodeURIComponent(a.username)}`}>Audit entries by {a.username}</Link></p>
    </>
  );
}
