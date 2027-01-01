import { execFileSync } from "node:child_process";
import { appendFileSync, existsSync } from "node:fs";
import { expect, test, type Page } from "@playwright/test";
import { STATE } from "./global-setup";

// Administrator delegation through the real console: an admin appoints and removes another admin from the
// website, the change takes effect on the other account's existing session without a new login, the audit
// trail records who did it, and the protections (operators, self-revoke) hold. Everything is reverted.

test.use({ storageState: STATE.verified });

async function submit(page: Page, type: string, player: string, reason: string) {
  await page.goto("/ops/admins");
  const form = page.locator(`.cmd-form:has(input[name=__type][value='${type}'])`);
  await form.locator("select[name=player]").selectOption({ value: player });
  await form.locator("input[name=__reason]").fill(reason);
  const button = form.locator("button[type=submit]");
  await button.click();
  await expect(button).toContainText(/^Confirm:/);
  await button.click();
  const status = form.getByRole("status");
  await expect(status).toContainText(/done|rejected|failed/i, { timeout: 25_000 });
  return (await status.innerText()).replace(/\s+/g, " ");
}

// ana is a competitor in the dev fixtures. Competing admins may not appoint or remove administrators, so the
// delegation flow needs her as a non-competing admin; the flag is flipped in the local dev database and restored.
function setCompetitor(value: boolean) {
  execFileSync("docker", ["exec", "larpsmp-postgres", "psql", "-U", "larpsmp", "-d", "larpsmp", "-qAt", "-c",
    `UPDATE account_participation SET competitor = ${value} WHERE account_id = (SELECT id FROM accounts WHERE username = 'ana')`]);
}

test.describe.serial("administrator delegation", () => {
  test.afterAll(() => setCompetitor(true));

  test("a competing admin cannot appoint an administrator", async ({ page }) => {
    const message = await submit(page, "admin.grant", "tom", "e2e: competing admin");
    expect(message).toMatch(/competing/i);
    expect(message).toMatch(/cannot appoint or remove/i);
    setCompetitor(false);
  });

  test("a reason is required before an admin role changes", async ({ page }) => {
    await page.goto("/ops/admins");
    const form = page.locator(".cmd-form:has(input[name=__type][value='admin.grant'])");
    await expect(form.locator("input[name=__reason]")).toHaveAttribute("required", "");
  });

  test("an admin appoints another admin, who is in immediately on their existing session, then removes them", async ({ page, browser, baseURL }) => {
    // tom is signed in as a plain competitor; /ops is closed to him.
    const tom = await (await browser.newContext({ storageState: STATE.member, baseURL })).newPage();
    await tom.goto("/ops");
    await expect(tom).toHaveURL(/\/me$/);

    expect(await submit(page, "admin.grant", "tom", "e2e: delegation test")).toMatch(/done/i);
    await page.goto("/ops/admins");
    await expect(page.locator("table.data-table").first()).toContainText("tom");

    // Same session, no new login, no email code.
    await tom.goto("/ops");
    await expect(tom).toHaveURL(/\/ops$/);
    await expect(tom.locator(".console__status")).toContainText(/Admin/);
    await tom.goto("/ops/economy");
    await expect(tom.locator("input[name=__type]").first()).toBeAttached();
    // ...but never operator-only controls.
    await expect(tom.locator('input[name=__type][value="policy.set"]')).toHaveCount(0);

    expect(await submit(page, "admin.revoke", "tom", "e2e: delegation test")).toMatch(/done/i);
    await tom.goto("/ops");
    await expect(tom).toHaveURL(/\/me$/);

    // The audit trail shows both changes with the reason, attributed to ana.
    await page.goto("/ops/admins");
    const history = page.locator("table.data-table").last();
    await expect(history).toContainText("Made admin");
    await expect(history).toContainText("Admin removed");
    await expect(history.locator("tbody tr").first()).toContainText("ana");
    await expect(history.locator("tbody tr").first()).toContainText("e2e: delegation test");
    await tom.context().close();
  });

  test("a server operator cannot be removed from the website and is not offered", async ({ page }) => {
    await page.goto("/ops/admins");
    const operators = page.locator("table.data-table").first().locator("tr", { hasText: "Operator" });
    const names = await operators.locator("td:first-child").allInnerTexts();
    const offered = await page.locator(".cmd-form:has(input[name=__type][value='admin.revoke']) select[name=player] option").allInnerTexts();
    for (const n of names) expect(offered.join("|")).not.toContain(n.replace(/\s*you$/, "").trim());
    expect(offered.join("|")).not.toContain("ana"); // nobody is offered their own removal
  });

  test("a console grant is recorded in the audit trail", async ({ page }) => {
    const fifo = process.env.E2E_CONSOLE_FIFO;
    test.skip(!fifo || !existsSync(fifo), "needs E2E_CONSOLE_FIFO pointing at the dev server console");
    appendFileSync(fifo!, "larp op sol\n");
    await expect.poll(async () => {
      await page.goto("/ops/admins");
      return page.locator("table.data-table").last().innerText();
    }, { timeout: 15_000 }).toMatch(/Made admin[\s\S]*sol[\s\S]*console/i);
    appendFileSync(fifo!, "larp deop sol\n");
    await expect.poll(async () => {
      await page.goto("/ops/admins");
      return page.locator("table.data-table").last().innerText();
    }, { timeout: 15_000 }).toMatch(/Admin removed[\s\S]*sol[\s\S]*console/i);
  });
});
