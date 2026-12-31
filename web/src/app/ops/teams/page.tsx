import type { Metadata } from "next";
import { CommandForm } from "@/components/CommandForm";
import { OpsHead } from "@/components/ops/OpsHead";
import { requireCapability } from "@/lib/dal";
import { formatMoney, teamInk } from "@/lib/format";
import { listAccounts, listTeams } from "@/lib/private/ops";

export const metadata: Metadata = { title: "Teams — Ops" };
export const dynamic = "force-dynamic";

const COLORS = ["blue", "red", "yellow", "green", "aqua", "gold", "light_purple", "white", "gray"].map((c) => ({ value: c, label: c.replace("_", " ") }));

export default async function TeamsOpsPage() {
  await requireCapability("admin_elevated");
  const [teams, accounts] = await Promise.all([listTeams(), listAccounts()]);
  const teamOpts = teams.map((t) => ({ value: t.slug, label: t.name }));
  const rv = "/ops/teams";
  return (
    <>
      <OpsHead title="Teams">Archived teams are hidden everywhere. Deleting a team archives it; its ledger history stays.</OpsHead>
      <div className="grid grid--3">
        {teams.map((t) => {
          const members = accounts.filter((a) => a.teamSlug === t.slug);
          return (
            <section key={t.id} className="panel">
              <div className="panel__title"><span className="team-name"><span className="swatch" style={{ background: teamInk(t.color) }} aria-hidden="true" />{t.name}</span> <span className="money">{formatMoney(t.wealth)}</span></div>
              <p className="muted" style={{ marginBottom: 8 }}><code>{t.slug}</code> · captain {t.captain ?? "none"}</p>
              <ul className="rows">
                {members.map((m) => (
                  <li key={m.id} className="row" style={{ gridTemplateColumns: "minmax(0,1fr) auto", minHeight: 40 }}>
                    <span>{m.username}<span className="row__sub">{m.participation === "COMPETITOR" ? `Tier ${m.tier ?? "–"}` : "Spectator"}{m.isCaptain ? " · captain" : ""}</span></span>
                    <span className="num">{formatMoney(m.balance)}</span>
                  </li>
                ))}
                {members.length === 0 ? <li className="muted">No members yet.</li> : null}
              </ul>
            </section>
          );
        })}
      </div>
      <h2 className="section__title" style={{ margin: "32px 0 12px" }}>Manage teams</h2>
      <div className="grid grid--2">
        <CommandForm type="captain.set" title="Set captain" description="The captain picks the auction bidder." submitLabel="Set captain" revalidate={rv}
          fields={{ team: { options: teamOpts }, player: { options: accounts.filter((a) => a.participation === "COMPETITOR").map((a) => ({ value: a.username, label: `${a.username}${a.teamName ? ` (${a.teamName})` : ""}` })) } }} />
        <CommandForm type="captain.clear" title="Clear captain" submitLabel="Clear captain" revalidate={rv} fields={{ team: { options: teamOpts } }} />
        <CommandForm type="team.create" title="Create team" submitLabel="Create team" revalidate={rv} fields={{ name: { label: "Name", help: "Letters, numbers, _ and - only" }, color: { options: COLORS } }} />
        <CommandForm type="team.rename" title="Rename team" submitLabel="Rename" revalidate={rv} fields={{ team: { options: teamOpts }, name: { label: "New name" } }} />
        <CommandForm type="team.color" title="Change colour" submitLabel="Change colour" revalidate={rv} fields={{ team: { options: teamOpts }, color: { options: COLORS } }} />
        <CommandForm type="team.delete" title="Delete team" description="Members become unassigned. The team is archived, not erased." submitLabel="Delete team" revalidate={rv} fields={{ team: { options: teamOpts } }} danger confirm="Members lose their team and the team leaves the board." />
      </div>
    </>
  );
}
