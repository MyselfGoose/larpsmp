import { expect, test } from "@playwright/test";

const PUBLIC = [
  "/", "/leaderboards/teams", "/leaderboards/players", "/leaderboards/kills", "/players", "/players/rex",
  "/teams", "/teams/red", "/activity", "/events", "/events/captures", "/events/ace-hunt",
  "/events/gladiators", "/events/auctions", "/events/finale", "/updates", "/login",
];

test.describe("public site", () => {
  for (const path of PUBLIC) {
    test(`${path} renders with one h1 and no client errors`, async ({ page }) => {
      const errors: string[] = [];
      page.on("pageerror", (e) => errors.push(e.message));
      page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()); });
      const res = await page.goto(path);
      expect(res?.status()).toBe(200);
      await expect(page.locator("h1")).toHaveCount(1);
      await expect(page.locator("body")).not.toContainText(/Something went wrong|undefined|NaN|\[object Object\]/);
      expect(errors).toEqual([]);
    });
  }

  test("unknown pages and players return 404", async ({ page }) => {
    expect((await page.goto("/definitely-not-a-page"))?.status()).toBe(404);
    expect((await page.goto("/players/nobody_like_this"))?.status()).toBe(404);
    expect((await page.goto("/teams/not-a-team"))?.status()).toBe(404);
  });

  test("design lab is not reachable outside development", async ({ request }) => {
    test.skip(process.env.E2E_PROD !== "1", "only meaningful against `next start`");
    expect((await request.get("/lab/mint")).status()).toBe(404);
  });

  test("security headers are set", async ({ request }) => {
    const res = await request.get("/");
    const h = res.headers();
    expect(h["x-frame-options"]).toBe("DENY");
    expect(h["x-content-type-options"]).toBe("nosniff");
    expect(h["content-security-policy"]).toContain("frame-ancestors 'none'");
    expect(h["x-powered-by"]).toBeUndefined();
  });

  test("live API exposes only the public model", async ({ request }) => {
    const res = await request.get("/api/live");
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(["idle", "live", "offline", "frozen", "closed"]).toContain(body.state);
    const text = JSON.stringify(body);
    for (const secret of ["intel", "restoreFailures", "eggRewardPending", "capturePending", "processor"]) expect(text).not.toContain(secret);
  });

  test("standings API validates input", async ({ request }) => {
    expect((await request.get("/api/standings/teams")).status()).toBe(200);
    const players = await (await request.get("/api/standings/players?limit=2")).json();
    expect(players.rows.length).toBeLessThanOrEqual(2);
    // Out-of-range or junk limits fall back to the default instead of erroring or dumping everything.
    const big = await request.get("/api/standings/players?limit=99999");
    expect(big.status()).toBe(200);
    const all = await (await request.get("/api/standings/players")).json();
    expect((await big.json()).rows.length).toBe(all.rows.length); // falls back to the default, never "everything"
    expect((await request.get("/api/standings/players?limit=1;drop table x")).status()).toBe(200);
    expect((await request.get("/api/standings/wallets")).status()).toBe(404);
  });

  test("health, pulse, finale and activity APIs answer without leaking", async ({ request }) => {
    expect(await (await request.get("/healthz")).json()).toEqual({ status: "ok" });
    const pulse = await (await request.get("/api/pulse")).json();
    expect(Object.keys(pulse).sort()).toEqual(["seq", "serverNow", "versions"]);
    expect((await request.get("/api/finale")).status()).toBe(200);
    const activity = await (await request.get("/api/activity?limit=100")).json();
    expect(activity.rows.length).toBeGreaterThan(0);
    // Admin adjustments and transfers touching a hidden-balance player (kai) would reveal the balance,
    // so they appear without an amount (V026 policy; game rewards and the fixed starting balance stay public).
    const MASKED = new Set(["ADD", "REMOVE", "SET", "TRANSFER", "REVERSAL"]);
    const kaiRows = activity.rows.filter((r: { source: string; destination: string; type: string }) => (r.source === "kai" || r.destination === "kai") && MASKED.has(r.type));
    expect(kaiRows.length).toBeGreaterThan(0);
    for (const r of kaiRows) expect(r.amount).toBeNull();
    const text = JSON.stringify(activity);
    expect(text).not.toMatch(/@|password|token|email/i);
  });

  test("hidden balances stay hidden on the public site", async ({ page }) => {
    // kai is on the hidden-balance list in the dev fixtures: no dollar figure may appear for them.
    await page.goto("/players");
    const row = page.locator(".rows > li, tbody tr").filter({ has: page.locator('a[href="/players/kai"]') });
    await expect(row).toHaveCount(1);
    await expect(row).toContainText(/hidden/i);
    await expect(row).not.toContainText(/\$\d/);
    await page.goto("/players/kai");
    const balance = page.locator("dl.kv > div").filter({ has: page.locator("dt", { hasText: /^Balance$/ }) });
    await expect(balance.locator("dd")).toHaveText("Hidden");
  });
});
