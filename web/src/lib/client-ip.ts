/**
 * Client IP for rate limiting, given how many reverse proxies in front of the app APPEND to
 * X-Forwarded-For (TRUSTED_PROXY_HOPS, default 1: e.g. nginx or Caddy alone). Entries a client
 * sends itself sit to the left of what trusted proxies append, so we count `hops` from the right.
 * hops = 0 means nothing in front appends: the header is ignored (it would be client-controlled).
 */
export function clientIpFrom(forwardedFor: string | null | undefined, realIp?: string | null, hops = 1): string {
  if (hops > 0) {
    const parts = (forwardedFor ?? "").split(",").map((p) => p.trim()).filter(Boolean);
    const pick = parts[parts.length - hops] ?? parts[0];
    if (pick) return pick;
  }
  return realIp?.trim() || "unknown";
}

/** TRUSTED_PROXY_HOPS from the environment (0-5); invalid or missing means 1. */
export function trustedProxyHops(raw = process.env.TRUSTED_PROXY_HOPS): number {
  const n = Number(raw);
  return raw !== undefined && Number.isInteger(n) && n >= 0 && n <= 5 ? n : 1;
}
