import { expect, test } from "@playwright/test";
import { STATE } from "./global-setup";

// The per-player page: everything about one player, with the management forms already aimed at them.

test.use({ storageState: STATE.admin });

test("the accounts table opens a coherent player page with forms aimed at that player", async ({ page }) => {
  await page.goto("/ops/accounts");
  await page.getByRole("link", { name: "Open tom" }).click();
  await expect(page).toHaveURL(/\/ops\/accounts\/tom$/);
  await expect(page.getByRole("heading", { level: 1, name: "tom" })).toBeVisible();
  // Every player-targeted form carries tom as a fixed value: nothing to pick, nothing to get wrong.
  const forms = page.locator(".cmd-form:has(input[name=player][type=hidden][value=tom])");
  expect(await forms.count()).toBeGreaterThanOrEqual(4);
  await expect(page.locator("h2", { hasText: "Recent ledger" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Give, take or set balance" })).toHaveAttribute("href", "/ops/economy?player=tom");
  // Economy opens with the player already chosen.
  await page.getByRole("link", { name: "Give, take or set balance" }).click();
  await expect(page.locator("select[name=player], select#player").first()).toHaveValue("tom");
});

test("an unknown player is a 404, and a hostile name is not echoed", async ({ page }) => {
  const res = await page.goto("/ops/accounts/no_such_player_x");
  expect(res?.status()).toBe(404);
  const res2 = await page.goto("/ops/accounts/%3Cscript%3Ealert(1)%3C%2Fscript%3E");
  expect(res2?.status()).toBe(404);
  expect(await page.content()).not.toContain("<script>alert(1)");
});

test("the player tier can be edited from the page and the form starts from the current value", async ({ page }) => {
  await page.goto("/ops/accounts/otto");
  const tier = page.locator(".cmd-form:has(input[name=__type][value='tier.set']) input[name=tier]");
  const before = await tier.inputValue();
  const next = before === "3" ? "2" : "3";
  const form = page.locator(".cmd-form:has(input[name=__type][value='tier.set'])");
  await tier.fill(next);
  await form.locator("button[type=submit]").click();
  await expect(form.getByRole("status")).toContainText(/done/i, { timeout: 25_000 });
  await page.goto("/ops/accounts/otto");
  await expect(tier).toHaveValue(next);
  // Put it back (when it had a tier at all).
  if (before !== "") {
    await tier.fill(before);
    await form.locator("button[type=submit]").click();
    await expect(form.getByRole("status")).toContainText(/done/i, { timeout: 25_000 });
  } else {
    const clear = page.locator(".cmd-form:has(input[name=__type][value='tier.clear'])");
    await clear.locator("button[type=submit]").click();
    await expect(clear.locator("button[type=submit]")).toContainText(/^Confirm:/);
    await clear.locator("button[type=submit]").click();
    await expect(clear.getByRole("status")).toContainText(/done/i, { timeout: 25_000 });
  }
});
