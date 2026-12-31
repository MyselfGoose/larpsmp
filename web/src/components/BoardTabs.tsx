import Link from "next/link";

export function BoardTabs({ current }: { current: "teams" | "players" | "kills" }) {
  const tabs = [["teams", "Teams"], ["players", "Players"], ["kills", "Kills"]] as const;
  return (
    <nav className="segmented" aria-label="Leaderboards">
      {tabs.map(([k, label]) => (
        <Link key={k} href={`/leaderboards/${k}`} className={`segmented__item${current === k ? " is-active" : ""}`} aria-current={current === k ? "page" : undefined} style={{ display: "inline-flex", alignItems: "center", textDecoration: "none" }}>{label}</Link>
      ))}
    </nav>
  );
}

