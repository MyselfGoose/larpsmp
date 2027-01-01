import { expect, test, type Page } from "@playwright/test";
import { STATE } from "./global-setup";

const OPS = ["/ops", "/ops/accounts", "/ops/teams", "/ops/economy", "/ops/audit", "/ops/schedule",
  "/ops/events/capture", "/ops/events/auction", "/ops/events/ace-hunt", "/ops/events/gladiator", "/ops/events/finale", "/ops/verify", "/ops/admins"];
const PORTAL = ["/me", "/me/wallet", "/me/kills", "/me/team", "/me/security"];

/**
 * Forge a command the way an attacker with an intercepting proxy would: submit the harmless
 * "sign out everywhere" form, rewrite the outgoing Server Action request to a different command
 * type with extra fields, and send it. If the rewrite cannot be applied the request is ABORTED,
 * so the original command never runs by accident.
 */
async function forgeCommand(page: Page, type: string, fields: Record<string, string>) {
  await page.goto("/me/security");
  let rewritten = false;
  await page.route("**/me/security", async (route) => {
    const req = route.request();
    if (req.method() !== "POST") return route.continue();
    const boundary = req.headers()["content-type"]?.match(/boundary=(.+)$/)?.[1];
    let body = req.postData() ?? "";
    const typePart = /(name="(_\d+_)__type"\r\n\r\n)[^\r]*/;
    const m = body.match(typePart);
    if (!boundary || !m) return route.abort();
    const prefix = m[2]!;
    body = body.replace(typePart, `$1${type}`);
    void prefix;
    rewritten = true;
    return route.continue({ postData: body });
  });
  const wrap = page.locator(".cmd-form:has(input[name=__type])").first();
  // Extra fields ride along as plain inputs (React leaves unknown inputs alone; it only re-sets __type).
  await wrap.locator("form").evaluate((f, fields) => {
    for (const [k, v] of Object.entries(fields)) {
      const i = document.createElement("input");
      i.type = "hidden"; i.name = k; i.value = v; f.appendChild(i);
    }
  }, fields);
  const submit = wrap.locator('form button[type="submit"]');
  await submit.click();
  if (/^Confirm:/.test((await submit.textContent()) ?? "")) await submit.click(); // two-step confirm
  await expect.poll(() => rewritten, { timeout: 10_000 }).toBe(true);
  return wrap;
}

test.describe("signed out", () => {
  for (const path of [...PORTAL, ...OPS]) {
    test(`${path} sends you to sign in`, async ({ page }) => {
      await page.goto(path);
      await expect(page).toHaveURL(/\/login$/);
    });
  }

  test("command status API needs a session", async ({ request }) => {
    expect((await request.get("/api/commands/00000000-0000-0000-0000-000000000000")).status()).toBe(401);
  });

  test("a forged session cookie is not a session", async ({ browser }) => {
    const context = await browser.newContext();
    await context.addCookies([{ name: "larp_session", value: "forged-token-value", domain: "localhost", path: "/" }]);
    const page = await context.newPage();
    await page.goto("/me");
    await expect(page).toHaveURL(/\/login/);
    await page.goto("/ops");
    await expect(page).toHaveURL(/\/login/);
    await context.close();
  });
});

test.describe("player (captain, not admin)", () => {
  test.use({ storageState: STATE.captain });

  for (const path of OPS) {
    test(`${path} is closed to players`, async ({ page }) => {
      await page.goto(path);
      await expect(page).toHaveURL(/\/me$/);
      await expect(page.locator(".console, .backoffice")).toHaveCount(0);
    });
  }

  test("portal pages load", async ({ page }) => {
    for (const path of PORTAL) {
      expect((await page.goto(path))?.status()).toBe(200);
      await expect(page.locator("h1")).toContainText(/rex/i);
    }
  });

  test("the nav offers no admin entry", async ({ page }) => {
    await page.goto("/me");
    await expect(page.locator('a[href^="/ops"]')).toHaveCount(0);
  });

  test("a tampered form cannot run an admin command", async ({ page }) => {
    const wrap = await forgeCommand(page, "money.give", { player: "rex", amount: "5000", __reason: "forged by e2e" });
    await expect(wrap).toContainText(/do not have permission/i, { timeout: 20_000 });
    // Still signed in (the original "sign out everywhere" command did not run instead).
    await page.goto("/me");
    await expect(page).toHaveURL(/\/me$/);
  });

  test("an unknown command type is refused", async ({ page }) => {
    const wrap = await forgeCommand(page, "wallet.sql_raw", {});
    await expect(wrap).toContainText(/unknown action/i, { timeout: 20_000 });
  });

  test("another account's command id is not visible", async ({ page }) => {
    const request = page.request; // carries this player's session cookie
    // A well-formed id that is not this player's command returns 404, never someone else's data.
    expect((await request.get("/api/commands/00000000-0000-0000-0000-000000000000")).status()).toBe(404);
    expect((await request.get("/api/commands/not-a-uuid")).status()).toBe(404);
  });
});

test.describe("player (not captain)", () => {
  test.use({ storageState: STATE.member });

  test("a non-captain cannot pick the auction bidder by forging the captain command", async ({ page }) => {
    const wrap = await forgeCommand(page, "captain.auction_rep", { player: "tom" });
    // The website lets captain commands through to the plugin, which checks captaincy against live tables.
    await expect(wrap).toContainText(/rejected/i, { timeout: 25_000 });
    await expect(wrap).toContainText("Only a team captain can do this.");
  });

  test("captain controls are not shown", async ({ page }) => {
    await page.goto("/me");
    await expect(page.locator('input[name=__type][value="captain.auction_rep"]')).toHaveCount(0);
  });
});

test.describe("admin with no email code (the normal case)", () => {
  test.use({ storageState: STATE.admin });

  for (const path of OPS.filter((p) => p !== "/ops/verify")) {
    test(`${path} opens straight away for an admin`, async ({ page }) => {
      expect((await page.goto(path))?.status(), path).toBe(200);
      await expect(page).toHaveURL(new RegExp(`${path}$`));
      await expect(page.locator(".console__status")).not.toContainText(/elevat/i);
    });
  }

  test("ops controls are offered without any verification", async ({ page }) => {
    await page.goto("/ops/economy");
    await expect(page.locator("input[name=__type]").first()).toBeAttached();
  });

  test("a step-up action is refused until a fresh email code is entered", async ({ page }) => {
    const wrap = await forgeCommand(page, "money.set", { player: "tom", amount: "0", expectedBalance: "0", __reason: "e2e" });
    await expect(wrap).toContainText(/fresh email code/i, { timeout: 20_000 });
  });
});

test.describe("verified admin", () => {
  test.use({ storageState: STATE.verified });

  test("every ops page loads with no client errors", async ({ page }) => {
    const errors: string[] = [];
    page.on("pageerror", (e) => errors.push(e.message));
    for (const path of OPS.filter((p) => p !== "/ops/verify")) {
      expect((await page.goto(path))?.status(), path).toBe(200);
      await expect(page.locator("h1")).toHaveCount(1);
    }
    expect(errors).toEqual([]);
  });

  test("operator-only controls are hidden from a plain admin", async ({ page }) => {
    await page.goto("/ops/accounts");
    await expect(page.locator('input[name=__type][value="policy.set"]')).toHaveCount(0);
    await page.goto("/ops/admins");
    await expect(page.locator('input[name=__type][value="policy.set"]')).toHaveCount(0);
  });

  test("an admin cannot remove their own admin role from the website", async ({ page }) => {
    const wrap = await forgeCommand(page, "admin.revoke", { player: "ana", __reason: "e2e self-revoke attempt" });
    await expect(wrap).toContainText(/cannot remove your own admin role|cannot appoint or remove administrators/i, { timeout: 25_000 });
  });

  test("a forged operator-only command is refused", async ({ page }) => {
    const wrap = await forgeCommand(page, "policy.set", { setting: "admin.self.money", value: "allow" });
    await expect(wrap).toContainText(/do not have permission/i, { timeout: 20_000 });
  });
});
