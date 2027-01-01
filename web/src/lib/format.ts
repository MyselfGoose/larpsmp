/**
 * Pure presentation helpers. No DB or React imports so they are trivially unit-testable
 * (see format.test.ts, run with `npm test`).
 */

/** Canonical team accent colors (WEB-F §C). Falls back to the DB-provided hex, then neutral. */
const TEAM_HEX = new Set(["#5555FF", "#FF5555", "#FFFF55"]);

/** Whole-dollar money, e.g. 1234 -> "$1,234". Negative values keep the sign inside. */
export function formatMoney(dollars: number): string {
  const rounded = Math.trunc(dollars);
  const sign = rounded < 0 ? "-" : "";
  const abs = Math.abs(rounded).toLocaleString("en-US");
  return `${sign}$${abs}`;
}

/** Money, or "Hidden" when the in-game visibility rules keep the amount private. */
export function formatMoneyOrHidden(dollars: number | null): string {
  return dollars == null ? "Hidden" : formatMoney(dollars);
}

/** Rank badge text, e.g. 1 -> "#1". */
export function formatRank(rank: number): string {
  return `#${rank}`;
}

/** Ordinal, e.g. 1 -> "1st", 2 -> "2nd", 11 -> "11th". Used in prose. */
export function ordinal(n: number): string {
  const abs = Math.abs(n);
  const tens = abs % 100;
  const ones = abs % 10;
  let suffix = "th";
  if (tens < 11 || tens > 13) {
    if (ones === 1) suffix = "st";
    else if (ones === 2) suffix = "nd";
    else if (ones === 3) suffix = "rd";
  }
  return `${n}${suffix}`;
}

/** Minecraft colour names (how teams store colour) to text-safe inks on the MINT ground. */
const TEAM_INK: Record<string, string> = {
  red: "#EA5A42", dark_red: "#D9533F", blue: "#7D93FF", dark_blue: "#7D93FF", aqua: "#4FD1D9",
  dark_aqua: "#4FB8C0", yellow: "#E9B53A", gold: "#E3B341", green: "#7DD58A", dark_green: "#6CC07A",
  light_purple: "#C08BFF", dark_purple: "#B07CF0", white: "#ECEDE6", gray: "#A7ADA3", dark_gray: "#8C9289",
  black: "#A7ADA3",
};
const HEX_INK: Record<string, string> = { "#5555FF": "#7D93FF", "#FF5555": "#EA5A42", "#FFFF55": "#E9B53A" };

/** Safe CSS colour for a team, from a colour name or #RRGGBB; never passes arbitrary DB text to CSS. */
export function teamInk(color: string | null | undefined): string {
  if (!color) return "#A7ADA3";
  const key = color.trim().toLowerCase();
  if (TEAM_INK[key]) return TEAM_INK[key];
  const upper = key.toUpperCase();
  if (HEX_INK[upper]) return HEX_INK[upper];
  if (/^#[0-9A-F]{6}$/.test(upper)) return upper;
  return "#A7ADA3";
}

/** Normalize a team color to a safe CSS hex; returns a neutral accent when unrecognized. */
export function teamColor(hex: string | null | undefined): string {
  return teamInk(hex);
}

/** Tier label, e.g. 1 -> "Tier 1"; null -> "—". */
export function formatTier(tier: number | null | undefined): string {
  return tier == null ? "—" : `Tier ${tier}`;
}

/** Compact relative time for the activity feed, e.g. "3m ago", "2h ago", "5d ago". */
export function timeAgo(when: Date, now: Date = new Date()): string {
  const seconds = Math.max(0, Math.floor((now.getTime() - when.getTime()) / 1000));
  if (seconds < 60) return "just now";
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  const days = Math.floor(hours / 24);
  return `${days}d ago`;
}

/** Absolute UTC timestamp for tooltips, e.g. "1 May 2026, 10:00 UTC". */
export function formatDateTime(when: Date): string {
  const date = when.toLocaleDateString("en-GB", {
    day: "numeric",
    month: "short",
    year: "numeric",
    timeZone: "UTC",
  });
  const time = when.toLocaleTimeString("en-GB", {
    hour: "2-digit",
    minute: "2-digit",
    timeZone: "UTC",
  });
  return `${date}, ${time} UTC`;
}

/** Title-case a raw status/phase token, e.g. "IN_PROGRESS" -> "In Progress". */
export function humanizeToken(raw: string): string {
  return titleCase(raw);
}

/** Human label for a wallet transaction type (public activity feed). Unknowns pass through. */
export function activityLabel(type: string): string {
  const map: Record<string, string> = {
    TRANSFER: "Payment",
    DEATH_PAYMENT: "Death payout",
    CAPTURE_REWARD: "Capture reward",
    EVENT_REWARD: "Event reward",
    AUCTION_PAYMENT: "Auction payment",
    ADMIN_CREDIT: "Admin credit",
    ADMIN_DEBIT: "Admin debit",
    STARTING_BALANCE: "Starting balance",
    FINALE_KIT: "Finale kit",
    FINALE_EGG: "Egg reward",
  };
  return map[type] ?? titleCase(type);
}

function titleCase(raw: string): string {
  return raw
    .toLowerCase()
    .split(/[_\s]+/)
    .filter(Boolean)
    .map((w) => w.charAt(0).toUpperCase() + w.slice(1))
    .join(" ");
}

/** URL path for a team, preferring the slug and falling back to the id. */
export function teamHref(slug: string | null | undefined, id: string): string {
  const key = slug && slug.length > 0 ? slug : id;
  return `/teams/${encodeURIComponent(key)}`;
}

/** URL path for a player profile. */
export function playerHref(username: string): string {
  return `/players/${encodeURIComponent(username)}`;
}

/** Time of day in the competition zone, e.g. "14:20". */
export function formatClock(when: Date, timeZone = "Europe/London"): string {
  return when.toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit", timeZone });
}

/** Day + time in the competition zone, e.g. "Sat 2 Jan, 19:00". */
export function formatWhen(when: Date, timeZone = "Europe/London"): string {
  return when.toLocaleString("en-GB", { weekday: "short", day: "numeric", month: "short", hour: "2-digit", minute: "2-digit", timeZone });
}

/** Short zone label, e.g. "GMT" / "BST". */
export function zoneLabel(when: Date, timeZone = "Europe/London"): string {
  return new Intl.DateTimeFormat("en-GB", { timeZone, timeZoneName: "short" }).formatToParts(when).find((p) => p.type === "timeZoneName")?.value ?? timeZone;
}

/** Standing line for a team plate/row: who leads by how much, or who is level. */
export function standingLine(opts: { rank: number | null; wealth: number; runnerUp: number | null; gapToLeader: number | null; tiedAtTop: boolean }): string {
  const { rank, wealth, runnerUp, gapToLeader, tiedAtTop } = opts;
  if (rank === 1) {
    if (tiedAtTop || (runnerUp != null && wealth - runnerUp <= 0)) return "Tied for the lead";
    return runnerUp != null ? `Leads by ${formatMoney(wealth - runnerUp)}` : "Leads";
  }
  return (gapToLeader ?? 0) > 0 ? `${formatMoney(gapToLeader ?? 0)} behind` : "Tied for the lead";
}

/** Short standing for a ranking row: "Leader", "Tied for the lead" or "$X behind". */
export function rowStanding(gapToLeader: number | null, tiedAtTop: boolean): string {
  if ((gapToLeader ?? 0) > 0) return `${formatMoney(gapToLeader ?? 0)} behind`;
  return tiedAtTop ? "Tied for the lead" : "Leader";
}
