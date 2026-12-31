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
