import "server-only";
import { getLive } from "./queries";

const FALLBACK = "Europe/London";
let cached: { zone: string; at: number } | null = null;

/** True when the runtime knows this IANA zone (guards against a typo stored in the database). */
export function isValidZone(zone: string): boolean {
  try {
    new Intl.DateTimeFormat("en-GB", { timeZone: zone });
    return true;
  } catch {
    return false;
  }
}

/**
 * The competition's configured time zone, for every timestamp the site prints. Cached for 30 s so
 * a page with several tables does not re-query; falls back to London when the database is
 * unavailable or holds an unknown zone, so a page never fails just because of a label.
 */
export async function competitionZone(): Promise<string> {
  const now = Date.now();
  if (cached && now - cached.at < 30_000) return cached.zone;
  let zone = FALLBACK;
  try {
    const live = await getLive();
    if (live?.timezone && isValidZone(live.timezone)) zone = live.timezone;
  } catch {
    /* keep fallback */
  }
  cached = { zone, at: now };
  return zone;
}
