import { expect, test, type APIRequestContext, type Page } from "@playwright/test";
import { STATE } from "./global-setup";

// Drives the real "Public visibility" controls as a verified admin and then reads the public
// site and API as an anonymous visitor: hiding must take the figures off every public path,
// and the controls must restore the original state. Changes and restores live dev settings.

const PUBLIC_PAGES = ["/", "/teams", "/teams/red", "/players", "/players/rex", "/leaderboards/teams", "/leaderboards/players"];
const PUBLIC_API = ["/api/standings/teams", "/api/standings/players"];

async function setVisibility(page: Page, type: "visibility.teamtotals" | "visibility.allplayers", state: "show" | "hide") {
  await page.goto("/ops/economy");
  const form = page.locator(`.cmd-form:has(input[name=__type][value='${type}'])`);
  await form.locator("select[name=state]").selectOption(state);
  const submit = form.locator("button[type=submit]");
  await submit.click();
  await expect(submit).toContainText(/^Confirm:/); // changing what the public sees asks first
  await submit.click();
  await expect(form.getByRole("status")).toContainText(/done/i, { timeout: 25_000 });
}

async function publicBodies(request: APIRequestContext): Promise<Map<string, string>> {
  const out = new Map<string, string>();
  for (const path of [...PUBLIC_PAGES, ...PUBLIC_API]) {
    const res = await request.get(path);
    expect(res.status(), path).toBeLessThan(500);
    out.set(path, await res.text());
  }
  return out;
}

/** What a visitor can read on the page: markup without the script payloads (React's `$150` chunk ids look like money). */
const visibleText = (body: string) => body.replace(/<script[\s\S]*?<\/script>/g, "");
/** Everything else the page ships, including props serialised for client components, un-escaped so field names match. */
const shipped = (body: string) => body.replace(/\\"/g, '"');

const figures = (body: string, key: string) => [...body.matchAll(new RegExp(`"${key}"\\s*:\\s*(\\d+)`, "g"))].map((m) => m[1]!);
const money = (n: string) => `$${Number(n).toLocaleString("en-US")}`;

test.use({ storageState: STATE.elevated });

test.describe.serial("public visibility controls", () => {
  test.afterAll(async ({ browser, baseURL }) => {
    // Never leave the dev competition hidden, whatever happened above.
    const ctx = await browser.newContext({ storageState: STATE.elevated, baseURL });
    const page = await ctx.newPage();
    for (const type of ["visibility.teamtotals", "visibility.allplayers"] as const) await setVisibility(page, type, "show").catch(() => {});
    await ctx.close();
  });

  test("hiding team totals takes every team wealth figure off the public site and API", async ({ page, playwright, baseURL }) => {
    const anon = await playwright.request.newContext({ baseURL });
    const before = await publicBodies(anon);
    const totals = figures(before.get("/api/standings/teams")!, "wealth");
    expect(totals.length, "team totals are public before hiding").toBeGreaterThan(0);
    // Sensitivity: the page check below only means something if the figure is visible to start with.
    expect(visibleText(before.get("/")!)).toContain(money(totals[0]!));
    // Linked hiding: with the totals hidden the player balances must go too, or visitors add them up.
    const balances = [...new Set(figures(before.get("/api/standings/players")!, "balance"))];
    expect(balances.length, "player balances are public before hiding").toBeGreaterThan(0);

    await setVisibility(page, "visibility.teamtotals", "hide");
    // The public read model trails the plugin's "done" by a moment, so poll until it settles.
    await expect
      .poll(
        async () => {
          const leaks: string[] = [];
          for (const [path, body] of await publicBodies(anon)) {
            for (const t of totals) {
              if (visibleText(body).includes(money(t))) leaks.push(`${path} prints ${money(t)}`);
              if (new RegExp(`"wealth"\\s*:\\s*${t}\\b`).test(shipped(body))) leaks.push(`${path} serves wealth ${t}`);
            }
            for (const b of balances) {
              if (new RegExp(`"balance"\\s*:\\s*${b}\\b`).test(shipped(body))) leaks.push(`${path} serves balance ${b} while totals are hidden`);
            }
            // The gap to the leader is a difference of two hidden totals: it must not leak them either.
            if (figures(shipped(body), "gap_to_leader").some((g) => Number(g) > 0)) leaks.push(`${path} serves a gap to the leader`);
          }
          return leaks;
        },
        { timeout: 10_000 },
      )
      .toEqual([]);

    await setVisibility(page, "visibility.teamtotals", "show");
    await expect
      .poll(async () => figures((await publicBodies(anon)).get("/api/standings/teams")!, "wealth"), { timeout: 10_000 })
      .toEqual(totals);
    await anon.dispose();
  });

  test("hiding all player balances takes every player figure off the public site and API", async ({ page, playwright, baseURL }) => {
    const anon = await playwright.request.newContext({ baseURL });
    const before = await publicBodies(anon);
    const balances = [...new Set(figures(before.get("/api/standings/players")!, "balance"))];
    expect(balances.length, "player balances are public before hiding").toBeGreaterThan(0);
    expect(balances.some((b) => visibleText(before.get("/players")!).includes(money(b)))).toBe(true);

    await setVisibility(page, "visibility.allplayers", "hide");
    await expect
      .poll(
        async () => {
          const leaks: string[] = [];
          for (const [path, body] of await publicBodies(anon)) {
            for (const b of balances) {
              if (new RegExp(`"balance"\\s*:\\s*${b}\\b`).test(shipped(body))) leaks.push(`${path} serves balance ${b}`);
              const playerView = path.startsWith("/players") || path.startsWith("/leaderboards/players") || path === "/";
              if (playerView && visibleText(body).includes(money(b))) leaks.push(`${path} prints ${money(b)}`);
            }
          }
          return leaks;
        },
        { timeout: 10_000 },
      )
      .toEqual([]);

    await setVisibility(page, "visibility.allplayers", "show");
    await anon.dispose();
  });
});
