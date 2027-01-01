/** Player-facing names for ledger transaction types. */
export const WALLET_LABEL: Record<string, string> = {
  STARTING_BALANCE: "Starting balance", ADD: "Credit from the bank", REMOVE: "Debit by the bank", SET: "Balance set by the bank",
  DEATH_PAYMENT: "Kill payout", TRANSFER: "Payment", CAPTURE_REWARD: "Capture reward", RESCUE_PAYMENT: "Rescue",
  EVENT_REWARD: "Event reward", AUCTION_PAYMENT: "Auction payment", FINALE_KIT: "Finale kit", FINALE_EGG: "Egg reward",
};
export const walletLabel = (t: string) => WALLET_LABEL[t] ?? t.toLowerCase().replace(/_/g, " ");

const SINGLE_WALLET_CREDIT = new Set(["ADD", "STARTING_BALANCE"]);
const SINGLE_WALLET_DEBIT = new Set(["REMOVE"]);

/**
 * Signed change to this wallet. Single-wallet rows (ADD/REMOVE/SET/STARTING_BALANCE) store the
 * affected wallet as the source, so "source" does not mean "money left". Prefer the recorded
 * before/after balances; otherwise decide by type.
 */
export function walletDelta(r: { type: string; amount: number; is_out: boolean; single: boolean; balance_before: number | null; balance_after: number | null }): number {
  if (r.balance_before != null && r.balance_after != null) return Number(r.balance_after) - Number(r.balance_before);
  const amount = Number(r.amount);
  if (r.single) {
    if (SINGLE_WALLET_CREDIT.has(r.type)) return amount;
    if (SINGLE_WALLET_DEBIT.has(r.type)) return -amount;
    return 0; // SET without balances: the change is unknown
  }
  return r.is_out ? -amount : amount;
}

export type LedgerRow = {
  id: string;
  type: string;
  amount: number;
  is_out: boolean;
  single: boolean;
  balance_before: number | null;
  balance_after: number | null;
  reason: string;
  counterparty: string | null;
  /** The other party's name on a two-sided row, from this player's point of view. */
  other_party: string | null;
  external_ref_id: string | null;
  parent_transaction_id: string | null;
  created_at: string;
};

export interface LedgerEntry {
  id: string;
  type: string;
  delta: number;
  balanceAfter: number | null;
  reason: string | null;
  counterparty: string | null;
  createdAt: string;
}

/**
 * One line per kill, not one per ledger row. A death payment is written as a parent row, one row per
 * paying wallet and a credit row, and every row that credits the killer carries the killer's own
 * before/after balances, so listing them all shows the same +amount several times. A death is therefore
 * collapsed to a single entry: the player's own payment row if they paid, otherwise the parent row. Other
 * transaction types are one row each. Newest first.
 */
export function groupLedger(rows: LedgerRow[]): LedgerEntry[] {
  const groups = new Map<string, LedgerRow[]>();
  for (const row of rows) {
    const key = row.type === "DEATH_PAYMENT" && row.external_ref_id ? `death:${row.external_ref_id}` : `tx:${row.id}`;
    const bucket = groups.get(key);
    if (bucket) bucket.push(row);
    else groups.set(key, [row]);
  }
  const entries: LedgerEntry[] = [];
  for (const bucket of groups.values()) {
    const own = bucket.find((r) => r.is_out);
    const parent = bucket.find((r) => r.parent_transaction_id == null);
    const rep = own ?? parent ?? bucket[0]!;
    let counterparty = rep.counterparty;
    if (bucket.length > 1 && !own) {
      const payers = [...new Set(bucket.map((r) => r.other_party).filter((n): n is string => !!n))];
      counterparty = payers.length === 1 ? payers[0]! : payers.length > 1 ? `${payers.length} players` : rep.counterparty;
    }
    entries.push({
      id: rep.id,
      type: rep.type,
      delta: walletDelta(rep),
      balanceAfter: rep.balance_after,
      reason: rep.reason || null,
      counterparty,
      createdAt: rep.created_at,
    });
  }
  return entries.sort((a, b) => (a.createdAt < b.createdAt ? 1 : a.createdAt > b.createdAt ? -1 : a.id < b.id ? -1 : 1));
}
