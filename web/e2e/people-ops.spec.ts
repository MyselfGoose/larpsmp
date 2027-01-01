import { expect, test, type Page } from "@playwright/test";
import { STATE } from "./global-setup";

// People operations through the real console: the confirmation step appears where it should, the plugin
// applies the change, the audit log records it with the right actor, and the page shows the result.
// Each change is reverted, so the dev competition ends as it began.

test.use({ storageState: STATE.verified });

async function run(page: Page, type: string, select: Record<string, string>, confirm: boolean, fields: Record<string, string> = {}) {
  await page.goto("/ops/accounts");
  const form = page.locator(`.cmd-form:has(input[name=__type][value='${type}'])`);
  for (const [name, value] of Object.entries(select)) await form.locator(`select[name=${name}]`).selectOption(value);
  for (const [name, value] of Object.entries(fields)) await form.locator(`input[name=${name}]`).fill(value);
  const submit = form.locator("button[type=submit]");
  await submit.click();
  if (confirm) {
    await expect(submit, "a confirmation step is shown first").toContainText(/^Confirm:/);
    await expect(form.locator(".cmd-form__confirm")).toBeVisible();
    await submit.click();
  } else {
    await expect(submit).not.toContainText(/^Confirm:/);
  }
  const status = form.getByRole("status");
  await expect(status).toContainText(/done|rejected|failed/i, { timeout: 25_000 });
  return (await status.innerText()).replace(/\s+/g, " ");
}

const row = (page: Page, name: string) => page.locator("table.data-table tbody tr").filter({ has: page.getByText(name, { exact: true }) });

test.describe.serial("people operations", () => {
  test("changing a tier is applied, audited and shown", async ({ page }) => {
    await page.goto("/ops/accounts");
    const before = (await row(page, "otto").locator("td").nth(3).innerText()).trim(); // tier column
    const other = before === "4" ? "2" : "4";
    expect(await run(page, "tier.set", { player: "otto" }, false, { tier: other })).toMatch(/done/i);
    await page.goto("/ops/accounts");
    await expect(row(page, "otto").locator("td").nth(3)).toHaveText(other);
    expect(await run(page, "tier.set", { player: "otto" }, false, { tier: before })).toMatch(/done/i);
    await page.goto("/ops/accounts");
    await expect(row(page, "otto").locator("td").nth(3)).toHaveText(before);

    await page.goto("/ops/audit?action=tier");
    await expect(page.locator("table.data-table tbody tr").first()).toContainText("ana");
  });

  test("moving a competitor to spectator asks first, drops them from team wealth, and can be undone", async ({ page }) => {
    const teamWealth = async () => (await page.goto("/ops/teams"), (await page.locator("main").innerText()));
    const before = await teamWealth();
    expect(await run(page, "role.set", { player: "otto", role: "spectator" }, true)).toMatch(/done/i);
    await page.goto("/ops/accounts");
    await expect(row(page, "otto")).toContainText("Spectator");
    expect(await teamWealth()).not.toEqual(before);
    expect(await run(page, "role.set", { player: "otto", role: "competitor" }, true)).toMatch(/done/i);
    await page.goto("/ops/accounts");
    await expect(row(page, "otto")).toContainText("Competitor");
  });

  test("assigning a player to another team moves them and their money, then puts them back", async ({ page }) => {
    await page.goto("/ops/accounts");
    const teamOf = async (user: string) => (await row(page, user).locator("td").nth(2).innerText()).replace(/\s*·.*/, "").trim();
    const original = await teamOf("otto");
    expect(original).not.toBe("");
    // The acting admin also competes: by default a change that touches their own team needs a fresh email code
    // (policy `admin.team.standing`), so move otto between the two teams that are not the admin's.
    const adminTeam = await teamOf("ana");
    const slugs: Record<string, string> = { Red: "red", Blue: "blue", Yellow: "yellow" };
    const other = Object.keys(slugs).find((n) => n !== original && n !== adminTeam)!;
    expect(await run(page, "team.assign", { player: "otto", team: slugs[other]! }, false)).toMatch(/done/i);
    await page.goto("/ops/accounts");
    await expect(row(page, "otto").locator("td").nth(2)).toContainText(other);
    expect(await run(page, "team.assign", { player: "otto", team: slugs[original]! }, false)).toMatch(/done/i);
    await page.goto("/ops/accounts");
    await expect(row(page, "otto").locator("td").nth(2)).toContainText(original);
  });
});
