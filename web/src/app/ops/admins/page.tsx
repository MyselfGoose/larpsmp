import type { Metadata } from "next";
import Link from "next/link";
import { CommandForm } from "@/components/CommandForm";
import { OpsHead } from "@/components/ops/OpsHead";
import { requireCapability } from "@/lib/dal";
import { formatWhen } from "@/lib/format";
import { getCompetitionState, listAccounts, listAdmins, listPermissionHistory, listPolicy } from "@/lib/private/ops";
import { CHOICE_LABELS, POLICY_SETTINGS, describeValue, effectiveValue } from "@/lib/policy-settings";

export const metadata: Metadata = { title: "Administrators — Ops" };
export const dynamic = "force-dynamic";

const ACTION_LABEL: Record<string, string> = {
  "admin.grant": "Made admin",
  "admin.revoke": "Admin removed",
  "operator.grant": "Made server operator",
  "operator.revoke": "Server operator removed",
};

export default async function AdminsPage() {
  const session = await requireCapability("admin");
  const [admins, accounts, history, policyRows, comp] = await Promise.all([
    listAdmins(), listAccounts(), listPermissionHistory(40), listPolicy(), getCompetitionState(),
  ]);
  const stored = new Map(policyRows.map((r) => [r.key, r.value]));
  const adminIds = new Set(admins.map((a) => a.id));
  const eligible = accounts.filter((a) => !adminIds.has(a.id)).map((a) => ({
    value: a.username,
    label: `${a.username}${a.participation === "COMPETITOR" ? ` · competitor${a.teamName ? ` (${a.teamName})` : ""}` : a.participation === "SPECTATOR" ? " · spectator" : ""}${a.emailVerified ? "" : " · email unverified"}`,
  }));
  const revocable = admins.filter((a) => !a.isOperator && a.username !== session.username)
    .map((a) => ({ value: a.username, label: a.username }));
  const operatorCount = admins.filter((a) => a.isOperator).length;
  const when = (d: Date | null) => (d ? formatWhen(d, comp.timezone) : "unknown");

  return (
    <>
      <OpsHead title="Administrators">
        {admins.length} accounts can run the competition from this site. An admin role belongs to the account: it stays until someone removes it, and
        it works the moment you sign in, in any browser. Changes apply to the website and to Minecraft within seconds.
      </OpsHead>

      <div className="panel" style={{ marginBottom: 24 }}>
        <h2 className="section__title" style={{ margin: "0 0 8px" }}>Admin or operator?</h2>
        <div className="grid grid--2">
          <div>
            <strong>Admin</strong>
            <p className="muted" style={{ margin: "4px 0 0" }}>
              Runs the competition: roster, teams, money, events, schedule. Other admins can grant and remove this role (with a fresh email code).
              Competing admins stay bound by the safeguards in the policy below.
            </p>
          </div>
          <div>
            <strong>Server operator</strong>
            <p className="muted" style={{ margin: "4px 0 0" }}>
              Unrestricted: also sets policy, schedules the cutoff, closes the bank and publishes results, and is a Minecraft op.
              Operators can only be added or removed from the server console (<code>/larp serverop</code>, <code>/larp serverdeop</code>), never from this site.
            </p>
          </div>
        </div>
        <p className="muted" style={{ margin: "12px 0 0" }}>
          First admin on a new server: run <code>/larp op &lt;account name&gt;</code> in the server console. The console is also the recovery route if every admin is locked out.
        </p>
      </div>

      <h2 className="section__title" style={{ margin: "0 0 12px" }}>Current administrators</h2>
      <div className="table-wrap" tabIndex={0}>
        <table className="data-table">
          <thead><tr><th scope="col">Account</th><th scope="col">Role</th><th scope="col">Also competes</th><th scope="col">Granted</th><th scope="col">By</th></tr></thead>
          <tbody>
            {admins.length === 0 ? <tr><td className="empty" colSpan={5}>No administrators yet. Run /larp op &lt;account&gt; in the server console.</td></tr> : admins.map((a) => (
              <tr key={a.id}>
                <td><Link href={`/ops/accounts?player=${encodeURIComponent(a.username)}`}>{a.username}</Link>{a.username === session.username ? <span className="row__sub">you</span> : null}</td>
                <td><span className={`badge${a.isOperator ? " badge--foil" : ""}`}>{a.isOperator ? "Operator" : "Admin"}</span></td>
                <td>{a.competes ? (a.teamName ?? "Competitor, no team") : <span className="muted">No</span>}</td>
                <td>{when(a.isOperator ? a.operatorGrantedAt : a.adminGrantedAt)}</td>
                <td>{(a.isOperator ? a.operatorGrantedBy : a.adminGrantedBy) || <span className="muted">unknown</span>}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {operatorCount === 0 && admins.length > 0 ? (
        <p className="callout callout--warn" style={{ marginTop: 12 }}>
          No server operator exists. Policy and bank-closing controls are unavailable until one is appointed from the console.
        </p>
      ) : null}

      <div className="grid grid--2" style={{ marginTop: 24 }}>
        <CommandForm type="admin.grant" title="Make someone an admin"
          description="They get the admin console immediately on their next page load and every /larp admin command in game. Needs a fresh email code from you."
          submitLabel="Make admin" revalidate="/ops/admins" fields={{ player: { options: eligible } }}
          confirm="This account will be able to change rosters, money and events. It is recorded in the audit log with your name." />
        <CommandForm type="admin.revoke" title="Remove an admin"
          description="Takes effect on their very next click, in every browser. Operators and yourself are not listed: use the console for those."
          submitLabel="Remove admin" revalidate="/ops/admins" fields={{ player: { options: revocable } }} danger
          confirm="This account loses every admin power straight away." />
      </div>

      <h2 className="section__title" style={{ margin: "32px 0 12px" }}>Safeguards on competing admins</h2>
      <p className="muted" style={{ margin: "0 0 12px" }}>
        These limit what an admin may do to their own account or team, or how much money they may move.{" "}
        {session.isOperator ? <>Change them on the <Link href="/ops/policy">Policy page</Link>.</> : "Only server operators can change them, so no admin can loosen the rules that bind admins."}
      </p>
      <div className="table-wrap" tabIndex={0}>
        <table className="data-table">
          <thead><tr><th scope="col">Setting</th><th scope="col">Now</th><th scope="col">What it does</th></tr></thead>
          <tbody>
            {POLICY_SETTINGS.filter((s) => s.group !== "Public visibility").map((s) => {
              const value = effectiveValue(s, stored.get(s.key));
              return (
                <tr key={s.key}>
                  <td>{s.label}</td>
                  <td><strong>{describeValue(s, value)}</strong>{value !== s.default ? <span className="row__sub">default {describeValue(s, s.default)}</span> : null}</td>
                  <td className="muted">{s.help}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      <p className="muted" style={{ marginTop: 8 }}>Choices: {Object.entries(CHOICE_LABELS).filter(([k]) => ["deny", "step_up", "allow"].includes(k)).map(([, v]) => v).join(", ")}.</p>

      <h2 className="section__title" style={{ margin: "32px 0 12px" }}>Permission changes</h2>
      <div className="table-wrap" tabIndex={0}>
        <table className="data-table">
          <thead><tr><th scope="col">When</th><th scope="col">Change</th><th scope="col">Account</th><th scope="col">By</th><th scope="col">From</th><th scope="col">Outcome</th><th scope="col">Reason</th></tr></thead>
          <tbody>
            {history.length === 0 ? <tr><td className="empty" colSpan={7}>No grants or removals recorded yet.</td></tr> : history.map((r) => (
              <tr key={r.id}>
                <td>{formatWhen(r.occurredAt, comp.timezone)}</td>
                <td>{ACTION_LABEL[r.action] ?? r.action}</td>
                <td>{r.targetId ?? <span className="muted">—</span>}</td>
                <td>{r.actor}</td>
                <td><span className="badge">{r.origin.toLowerCase()}</span></td>
                <td>{r.outcome ?? <span className="muted">—</span>}</td>
                <td>{r.reason ?? <span className="muted">—</span>}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p style={{ marginTop: 12 }}><Link className="button" href="/ops/audit">Full audit log</Link></p>
    </>
  );
}
