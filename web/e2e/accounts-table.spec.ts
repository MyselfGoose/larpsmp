import { expect, test } from "@playwright/test";
import { STATE } from "./global-setup";

// The accounts console: filter, sort and "Manage" (preselects the player in every form below the table).

test.use({ storageState: STATE.elevated });

const names = (page: import("@playwright/test").Page) => page.locator("table.data-table tbody tr td:first-child strong").allInnerTexts();

test("filter narrows the table and says how many match", async ({ page }) => {
  await page.goto("/ops/accounts");
  const all = await names(page);
  expect(all.length).toBeGreaterThan(3);
  const term = all[0]!.toLowerCase();
  await page.getByLabel("Filter accounts").fill(term);
  const rows = await page.locator("table.data-table tbody tr").allInnerTexts();
  expect(rows.length).toBeGreaterThan(0);
  expect(rows.length).toBeLessThan(all.length);
  expect(rows.every((r) => r.toLowerCase().includes(term))).toBe(true);
  await expect(page.getByText(`${rows.length} of ${all.length}`)).toBeVisible();
  await page.getByLabel("Filter accounts").fill("zzzz-no-such-account");
  await expect(page.getByText("No account matches")).toBeVisible();
  await page.getByLabel("Filter accounts").fill("");
  expect(await names(page)).toEqual(all);
});

test("sorting by balance orders the rows and flips on a second click", async ({ page }) => {
  await page.goto("/ops/accounts");
  const bal = async () => (await page.locator("table.data-table tbody tr td:nth-child(5)").allInnerTexts()).map((t) => Number(t.replace(/[^0-9.-]/g, "")));
  await page.getByRole("button", { name: /^Balance/ }).click();
  const asc = await bal();
  expect(asc).toEqual([...asc].sort((a, b) => a - b));
  await expect(page.locator("th[aria-sort=ascending]")).toContainText("Balance");
  await page.getByRole("button", { name: /^Balance/ }).click();
  const desc = await bal();
  expect(desc).toEqual([...desc].sort((a, b) => b - a));
});

test("Manage preselects that player in the change forms", async ({ page }) => {
  await page.goto("/ops/accounts");
  const target = (await names(page)).find((n) => n === "otto") ?? (await names(page))[0]!;
  await page.getByRole("link", { name: `Manage ${target}` }).click();
  await expect(page).toHaveURL(new RegExp(`player=${target}`));
  await expect(page.getByRole("heading", { name: `Change ${target}` })).toBeVisible();
  for (const type of ["tier.set", "role.set", "visibility.player"]) {
    await expect(page.locator(`.cmd-form:has(input[name=__type][value='${type}']) select[name=player]`)).toHaveValue(target);
  }
  // An unknown name in the URL selects nobody.
  await page.goto("/ops/accounts?player=not-a-real-account");
  await expect(page.locator(".cmd-form:has(input[name=__type][value='tier.set']) select[name=player]")).toHaveValue("");
});

test("the money form follows policy: own balance blocked, a teammate needs a code, others do not", async ({ page }) => {
  await page.goto("/ops/economy");
  const stepUp = page.getByText("Needs a fresh email code (30 min)");
  const blocked = page.getByText(/Policy does not allow an admin to change/);
  const submit = page.getByRole("button", { name: "Give money" });
  await page.locator("#money-amount").fill("1");
  await page.locator("#money-player").selectOption("ana"); // the signed-in admin
  await expect(blocked).toBeVisible();
  await expect(submit).toBeDisabled();
  await page.locator("#money-player").selectOption("tom"); // on ana's team
  await expect(stepUp).toBeVisible();
  await expect(blocked).toBeHidden();
  await page.locator("#money-player").selectOption("rex"); // another team
  await expect(stepUp).toBeHidden();
  await expect(submit).toBeEnabled();
});

test("the policy page is for operators only", async ({ page }) => {
  await page.goto("/ops/policy");
  await expect(page).toHaveURL(/\/ops$/);
  await expect(page.getByRole("link", { name: "Policy" })).toHaveCount(0);
});
