import "server-only";
import { getActivityFeed, getKillStandings, getPlayerStandings, getTeamStandings } from "@/lib/queries";
import { toPublicActivityItem, type PublicActivityItem } from "@/lib/activity";

/** Same live public read-model data for every prototype direction. */
export interface LabData {
  teams: { slug: string; name: string; color: string; wealth: number; rank: number; gap: number; share: number }[];
  players: { username: string; team: string | null; color: string | null; balance: number; rank: number }[];
  killers: { username: string; color: string | null; kills: number }[];
  activity: PublicActivityItem[];
  total: number;
}

export async function loadLabData(): Promise<LabData> {
  const [teams, players, killers, feed] = await Promise.all([
    getTeamStandings(), getPlayerStandings(6), getKillStandings(3), getActivityFeed(0, 7),
  ]);
  const total = teams.reduce((s, t) => s + (t.wealth ?? 0), 0);
  return {
    teams: teams.map((t) => ({
      slug: t.team_slug, name: t.team_name, color: t.team_color, wealth: t.wealth ?? 0, rank: t.rank ?? 0,
      gap: t.gap_to_leader ?? 0, share: total ? (t.wealth ?? 0) / total : 0,
    })),
    players: players.map((p) => ({ username: p.username, team: p.team_name, color: p.team_color, balance: p.balance, rank: p.rank })),
    killers: killers.map((k) => ({ username: k.username, color: k.team_color, kills: k.kills })),
    activity: feed.rows.map(toPublicActivityItem),
    total,
  };
}

export const INK: Record<string, string> = { red: "#EA5A42", blue: "#6F8BFF", yellow: "#E9B53A", green: "#7DD58A", aqua: "#4FD1D9", gold: "#E3B341", light_purple: "#C08BFF", white: "#ECEDE6", gray: "#A7ADA3" };
export const ink = (c: string | null | undefined) => (c && INK[c]) || "#A7ADA3";
export const money = (n: number) => `$${n.toLocaleString("en-US")}`;
export function describe(a: PublicActivityItem): string {
  if (a.type === "ADD" || a.type === "REMOVE" || a.type === "SET") a = { ...a, destination: a.destination ?? a.source };
  const amt = a.amount == null ? "" : ` ${money(a.amount)}`;
  switch (a.type) {
    case "DEATH_PAYMENT": return `${a.destination ?? "?"} killed ${a.victim ?? a.source ?? "?"}${amt}`;
    case "RESCUE_PAYMENT": return `Rescue paid to ${a.destination}${amt}`;
    case "EVENT_REWARD": return `${a.destination} won an event${amt}`;
    case "AUCTION_PAYMENT": return `${a.source} paid for an auction lot${amt}`;
    case "REMOVE": return `Admin took${amt} from ${a.source}`;
    case "SET": return `Admin set ${a.destination ?? a.source}'s balance`;
    case "TRANSFER": return `${a.source} paid ${a.destination}${amt}`;
    case "CAPTURE_REWARD": return `${a.destination} captured${amt}`;
    case "ADD": return `Admin gave ${a.destination}${amt}`;
    case "STARTING_BALANCE": return `${a.destination} joined with${amt}`;
    default: return `${a.type.toLowerCase().replace(/_/g, " ")}${a.destination ? ` · ${a.destination}` : ""}${amt}`;
  }
}
export const hhmm = (iso: string) => new Date(iso).toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit", timeZone: "Europe/London" });
