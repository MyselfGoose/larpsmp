"use client";

import Link from "next/link";
import { useMemo, useState } from "react";
import { formatMoney, teamInk } from "@/lib/format";
import type { OpsAccount } from "@/lib/private/ops";

type SortKey = "username" | "role" | "team" | "tier" | "balance";

const roleOf = (a: OpsAccount) => (a.participation === "COMPETITOR" ? "Competitor" : a.participation === "SPECTATOR" ? "Spectator" : "");

/** Accounts with a filter box and sortable columns. "Manage" preselects the player in the forms below. */
export function AccountsTable({ accounts, selected }: { accounts: OpsAccount[]; selected?: string }) {
  const [q, setQ] = useState("");
  const [sort, setSort] = useState<{ key: SortKey; dir: 1 | -1 }>({ key: "username", dir: 1 });

  const rows = useMemo(() => {
    const needle = q.trim().toLowerCase();
    const shown = needle
      ? accounts.filter((a) => [a.username, a.teamName ?? "", roleOf(a), a.isAdmin ? "admin" : "", a.isOperator ? "operator" : ""].some((v) => v.toLowerCase().includes(needle)))
      : accounts;
    const val = (a: OpsAccount): string | number =>
      sort.key === "username" ? a.username.toLowerCase()
        : sort.key === "role" ? roleOf(a)
        : sort.key === "team" ? (a.teamName ?? "").toLowerCase()
        : sort.key === "tier" ? (a.tier ?? -1)
        : a.balance;
    return [...shown].sort((x, y) => {
      const a = val(x), b = val(y);
      const c = typeof a === "number" && typeof b === "number" ? a - b : String(a).localeCompare(String(b));
      return c * sort.dir || x.username.localeCompare(y.username);
    });
  }, [accounts, q, sort]);

  const head = (key: SortKey, label: string, num = false) => (
    <th scope="col" className={num ? "num" : undefined} aria-sort={sort.key === key ? (sort.dir === 1 ? "ascending" : "descending") : "none"}>
      <button type="button" className={`th-sort${sort.key === key ? (sort.dir === 1 ? " th-sort--asc" : " th-sort--desc") : ""}`} onClick={() => setSort((s) => (s.key === key ? { key, dir: s.dir === 1 ? -1 : 1 } : { key, dir: 1 }))}>
        {label}
      </button>
    </th>
  );

  return (
    <>
      <div className="table-filter">
        <label htmlFor="acct-filter" className="sr-only">Filter accounts</label>
        <input id="acct-filter" type="text" value={q} onChange={(e) => setQ(e.target.value)} placeholder="Filter by name, team or role" autoComplete="off" spellCheck={false} />
        <span className="muted" aria-live="polite">{rows.length === accounts.length ? `${accounts.length} accounts` : `${rows.length} of ${accounts.length}`} · select a name to change that player, or Open for everything about them</span>
      </div>
      <div className="table-wrap" tabIndex={0}>
        <table className="data-table">
          <thead>
            <tr>{head("username", "Player")}{head("role", "Role")}{head("team", "Team")}{head("tier", "Tier", true)}{head("balance", "Balance", true)}<th scope="col">Flags</th><th scope="col"><span className="sr-only">Open</span></th></tr>
          </thead>
          <tbody>
            {rows.map((a) => (
              <tr key={a.id} aria-current={selected === a.username ? "true" : undefined}>
                <td><Link className="cell-link" href={`/ops/accounts?player=${encodeURIComponent(a.username)}#change`} scroll={false} aria-label={`Manage ${a.username}`}><strong>{a.username}</strong></Link></td>
                <td>{roleOf(a) || <span className="muted">None</span>}</td>
                <td>{a.teamName ? <span className="team-name"><span className="swatch" style={{ background: teamInk(a.teamColor) }} aria-hidden="true" />{a.teamName}{a.isCaptain ? " · captain" : ""}</span> : <span className="muted">—</span>}</td>
                <td className="num">{a.tier ?? "—"}</td>
                <td className="num">{formatMoney(a.balance)}</td>
                <td><div className="badges">
                  {a.isOperator ? <span className="badge">Operator</span> : null}
                  {a.isAdmin ? <span className="badge">Admin</span> : null}
                  {a.isHidden ? <span className="badge">Hidden balance</span> : null}
                  {!a.emailVerified ? <span className="badge">Email unverified</span> : null}
                </div></td>
                <td><Link href={`/ops/accounts/${encodeURIComponent(a.username)}`} aria-label={`Open ${a.username}`}>Open</Link></td>
              </tr>
            ))}
            {rows.length === 0 ? <tr><td colSpan={7} className="muted">No account matches “{q}”.</td></tr> : null}
          </tbody>
        </table>
      </div>
    </>
  );
}
