import { createHmac } from "node:crypto";

/**
 * Keyed hash of a client address for rate-limit and session records (raw addresses are never stored).
 * Keyed with a server secret so a leaked table of hashes cannot be reversed by hashing the whole IPv4
 * space; without a secret it falls back to a fixed key (still one-way, but guessable), which production
 * logs a warning for.
 */
export function hashIpWith(ip: string, secret: string): string {
  return createHmac("sha256", secret).update(ip).digest("hex").slice(0, 16);
}

export const LEGACY_IP_HASH_KEY = "larp-ip-v1";
