import type { Metadata } from "next";
import { CommandForm } from "@/components/CommandForm";
import { OpsHead } from "@/components/ops/OpsHead";
import { requireCapability } from "@/lib/dal";
import { formatMoney, teamInk } from "@/lib/format";
import { listAccounts, listTeams } from "@/lib/private/ops";

export const metadata: Metadata = { title: "Accounts — Ops" };
export const dynamic = "force-dynamic";

export default async function AccountsPage() {
  const session = await requireCapability("admin_elevated");
  const [accounts, teams] = await Promise.all([listAccounts(), listTeams()]);
  const players = accounts.map((a) => ({ value: a.username, label: a.username }));
  const teamOpts = teams.map((t) => ({ value: t.slug, label: t.name }));
  const rv = "/ops/accounts";
  return (
    <>
      <OpsHead title="Accounts">{accounts.length} accounts. Roles, tiers and teams change through the plugin, exactly like <code>/larp</code> in-game.</OpsHead>
      <div className="table-wrap" tabIndex={0}>
        <table className="data-table">
          <thead><tr><th scope="col">Player</th><th scope="col">Role</th><th scope="col">Team</th><th scope="col" className="num">Tier</th><th scope="col" className="num">Balance</th><th scope="col">Flags</th></tr></thead>
          <tbody>
            {accounts.map((a) => (
              <tr key={a.id}>
                <td><strong>{a.username}</strong></td>
                <td>{a.participation === "COMPETITOR" ? "Competitor" : a.participation === "SPECTATOR" ? "Spectator" : <span className="muted">None</span>}</td>
                <td>{a.teamName ? <span className="team-name"><span className="swatch" style={{ background: teamInk(a.teamColor) }} aria-hidden="true" />{a.teamName}{a.isCaptain ? " · captain" : ""}</span> : <span className="muted">—</span>}</td>
                <td className="num">{a.tier ?? "—"}</td>
                <td className="num">{formatMoney(a.balance)}</td>
                <td style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                  {a.isOperator ? <span className="badge">Operator</span> : null}
                  {a.isAdmin ? <span className="badge">Admin</span> : null}
                  {a.isHidden ? <span className="badge">Hidden balance</span> : null}
                  {!a.emailVerified ? <span className="badge">Email unverified</span> : null}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <h2 className="section__title" style={{ margin: "32px 0 12px" }}>Change a player</h2>
      <div className="grid grid--2">
        <CommandForm type="role.set" title="Set role" description="Competitors hold money and count toward team wealth; spectators don’t." submitLabel="Set role" confirm="Changing a role changes team wealth and what this player can do." revalidate={rv}
          fields={{ player: { options: players }, role: { options: [{ value: "competitor", label: "Competitor" }, { value: "spectator", label: "Spectator" }] } }} />
        <CommandForm type="team.assign" title="Assign to team" submitLabel="Assign" revalidate={rv} fields={{ player: { options: players }, team: { options: teamOpts } }} />
        <CommandForm type="tier.set" title="Set tier" description="Tier sets the kill reward this player is worth." submitLabel="Set tier" revalidate={rv} fields={{ player: { options: players } }} />
        <CommandForm type="visibility.player" title="Balance visibility" description="Hide one player’s balance from the public board and sidebar." submitLabel="Apply" revalidate={rv}
          fields={{ player: { options: players }, state: { options: [{ value: "show", label: "Show" }, { value: "hide", label: "Hide" }] } }} />
        <CommandForm type="team.unassign" title="Remove from team" submitLabel="Remove" revalidate={rv} fields={{ player: { options: players } }} danger confirm="The player leaves their team; their money leaves the team’s total." />
        <CommandForm type="role.clear" title="Clear role" submitLabel="Clear role" revalidate={rv} fields={{ player: { options: players } }} danger confirm="The player stops being a competitor or spectator." />
        <CommandForm type="tier.clear" title="Clear tier" submitLabel="Clear tier" confirm="The player will have no tier until you set one again." revalidate={rv} fields={{ player: { options: players } }} />
        <CommandForm type="auth.sessions.revoke" title="Sign a player out" description="Ends their web sessions and remember-me logins and kicks them if online." submitLabel="Sign out" revalidate={rv} fields={{ player: { options: players } }} danger confirm="All of this player’s logins end now." />
      </div>

      {session.isOperator ? (
        <>
          <h2 className="section__title" style={{ margin: "32px 0 12px" }}>Admin access (operators only)</h2>
          <div className="grid grid--2">
            <CommandForm type="admin.grant" title="Grant admin" description="Gives full plugin admin. They still need their own email code to use the website." submitLabel="Grant admin" revalidate={rv} fields={{ player: { options: players } }} danger confirm="This player gets every admin power." />
            <CommandForm type="admin.revoke" title="Revoke admin" submitLabel="Revoke admin" revalidate={rv} fields={{ player: { options: accounts.filter((a) => a.isAdmin).map((a) => ({ value: a.username, label: a.username })) } }} danger confirm="This player loses admin immediately." />
          </div>
        </>
      ) : null}
    </>
  );
}
