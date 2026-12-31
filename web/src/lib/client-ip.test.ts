import { test } from "node:test";
import assert from "node:assert/strict";
import { clientIpFrom, trustedProxyHops } from "./client-ip.ts";

test("one proxy: trusts the entry it appended, not the client-supplied ones", () => {
  assert.equal(clientIpFrom("6.6.6.6, 203.0.113.9"), "203.0.113.9");
  assert.equal(clientIpFrom("203.0.113.9"), "203.0.113.9");
});
test("two proxies (CDN + nginx): the client is second from the right", () => {
  assert.equal(clientIpFrom("6.6.6.6, 203.0.113.9, 10.0.0.2", null, 2), "203.0.113.9");
});
test("no proxy: X-Forwarded-For is client-controlled and ignored", () => {
  assert.equal(clientIpFrom("6.6.6.6", "198.51.100.2", 0), "198.51.100.2");
  assert.equal(clientIpFrom("6.6.6.6", null, 0), "unknown");
});
test("falls back to x-real-ip, then unknown", () => {
  assert.equal(clientIpFrom(null, "198.51.100.2"), "198.51.100.2");
  assert.equal(clientIpFrom("", null), "unknown");
  assert.equal(clientIpFrom(" , "), "unknown");
});
test("TRUSTED_PROXY_HOPS parsing", () => {
  assert.equal(trustedProxyHops(undefined), 1);
  assert.equal(trustedProxyHops("2"), 2);
  assert.equal(trustedProxyHops("0"), 0);
  assert.equal(trustedProxyHops("-1"), 1);
  assert.equal(trustedProxyHops("abc"), 1);
});
