/**
 * Pure live-strip model from the public_live row (V030). Only reads runtime.public fields the
 * game already shows every player (boss bars, broadcasts). No DB/React imports: unit-tested.
 */
export type StripState = "live" | "offline" | "frozen" | "closed" | "idle";
export interface StripModel {
  state: StripState;
  label: string;
  items: string[];
  beatAt: string | null;
}
export interface LiveRow {
  beat_at: Date | null;
  runtime: Record<string, unknown>;
  frozen_at: Date | null;
  results_published_at: Date | null;
}

export const OFFLINE_AFTER_MS = 30_000;

type Obj = Record<string, unknown>;
const obj = (v: unknown): Obj => (v && typeof v === "object" && !Array.isArray(v) ? (v as Obj) : {});
const num = (v: unknown): number | null => (typeof v === "number" && Number.isFinite(v) ? v : null);
const str = (v: unknown): string | null => (typeof v === "string" && v.length > 0 && v.length < 80 ? v : null);
const phase = (v: unknown) => (str(v) ?? "").toLowerCase().replace(/_/g, " ");

export function stripModel(row: LiveRow | null, teamNames: Map<string, string>, now = new Date()): StripModel {
  const beatAt = row?.beat_at ? row.beat_at.toISOString() : null;
  // No row at all means the plugin has never written state: that is offline, not idle.
  if (!row) return { state: "offline", label: "Server offline", items: ["The game server has not reported in yet"], beatAt };
  if (row.results_published_at) return { state: "closed", label: "Final", items: ["Results are published"], beatAt };
  if (row.frozen_at) return { state: "frozen", label: "Bank closed", items: ["The final cutoff has passed; balances are locked"], beatAt };
  const fresh = row.beat_at != null && now.getTime() - row.beat_at.getTime() < OFFLINE_AFTER_MS;
  if (!fresh) return { state: "offline", label: "Server offline", items: ["Standings show the last saved balances"], beatAt };

  const rt = obj(row.runtime);
  const items: string[] = [];
  const cap = obj(rt.capture);
  if (cap.active === true) {
    const team = str(cap.teamId) ? teamNames.get(cap.teamId as string) : undefined;
    const pct = num(cap.percent);
    items.push(`Capture at ${str(cap.pointName) ?? str(cap.pointId) ?? "a point"}${team ? ` · ${team} holding${pct != null ? ` ${Math.floor(pct)}%` : ""}` : " · contested"}`);
  }
  const auc = obj(rt.auction);
  if (auc.active === true) {
    const lot = obj(auc.lot);
    const n = num(lot.number);
    items.push(n != null ? `Auction · lot ${n}${str(lot.theme) ? ` (${lot.theme})` : ""}` : "Auction open");
  }
  const ace = obj(rt.acehunt);
  if (ace.active === true) {
    const living = Array.isArray(ace.livingAceTeams) ? ace.livingAceTeams.length : null;
    items.push(`Ace Hunt · ${phase(ace.phase) || "running"}${living != null ? ` · ${living} ace${living === 1 ? "" : "s"} alive` : ""}`);
  }
  const glad = obj(rt.gladiators);
  if (glad.active === true) {
    const i = num(glad.scheduleIndex), len = num(glad.scheduleLength);
    items.push(`Gladiators${i != null && len ? ` · bout ${Math.min(i + 1, len)} of ${len}` : ""}${glad.fightActive === true ? " · fight on" : ""}`);
  }
  const fin = obj(rt.finale);
  if (fin.active === true) {
    const stage = num(fin.stage);
    items.push(`Finale${stage != null ? ` · stage ${stage}` : ""}${fin.paused === true ? " · paused" : ""}`);
  }
  if (rt.moneyFrozen === true) return { state: "frozen", label: "Money frozen", items: ["Admins have paused all money movement", ...items], beatAt };
  if (items.length === 0) return { state: "idle", label: "", items: [], beatAt };
  return { state: "live", label: "Live", items, beatAt };
}
