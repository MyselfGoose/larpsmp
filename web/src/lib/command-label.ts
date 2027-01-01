/** Readable name for a web command type, e.g. "killmoney.global" -> "Kill money: global". */
const GROUPS: Record<string, string> = {
  money: "Money", killmoney: "Kill money", killreward: "Kill reward", visibility: "Visibility", role: "Role", tier: "Tier",
  team: "Team", captain: "Captain", admin: "Admin", auth: "Sign-in", self: "Account", capture: "Capture", auction: "Auction",
  acehunt: "Ace Hunt", gladiators: "Gladiators", finale: "Finale", competition: "Competition", spawn: "Spawn",
};

export function commandLabel(type: string): string {
  const [group, ...rest] = type.split(".");
  const head = GROUPS[group ?? ""] ?? (group ? group.charAt(0).toUpperCase() + group.slice(1) : type);
  const action = rest.join(" ").replace(/[._]/g, " ").trim();
  return action ? `${head}: ${action}` : head;
}
