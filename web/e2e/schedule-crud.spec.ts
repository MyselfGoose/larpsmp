import { expect, test, type Page } from "@playwright/test";
import { STATE } from "./global-setup";

// Schedule CRUD as a plain admin (no email code): create, edit in place, delete. Leaves nothing behind.

test.use({ storageState: STATE.admin });

const LABEL = `e2e entry ${Date.now()}`;
const row = (page: Page, label: string) => page.locator("table.data-table tbody tr").filter({ hasText: label });

async function send(page: Page, form: ReturnType<Page["locator"]>) {
  await form.locator("button[type=submit]").click();
  await expect(form.getByRole("status")).toContainText(/done|rejected|failed/i, { timeout: 25_000 });
  await expect(form.getByRole("status")).toContainText(/done/i);
}

test.describe.serial("schedule CRUD", () => {
  test("create, edit in place, delete", async ({ page }) => {
    await page.goto("/ops/schedule");
    const add = page.locator(".cmd-form:has(input[name=__type][value='competition.schedule_upsert'])").last();
    await add.locator("select[name=kind]").selectOption("other");
    await add.locator("input[name=label]").fill(LABEL);
    await add.locator("input[data-instant=startsAt]").fill("2031-06-01T18:00");
    await add.locator("input[name=notes]").fill("first version");
    await send(page, add);

    await page.goto("/ops/schedule");
    await expect(row(page, LABEL)).toHaveCount(1);
    await expect(row(page, LABEL)).toContainText("first version");

    // Edit: the form is prefilled from the entry, and saving changes the same row.
    await row(page, LABEL).locator("summary", { hasText: "Edit" }).click();
    const edit = row(page, LABEL).locator(".cmd-form:has(input[name=__type][value='competition.schedule_upsert'])");
    await expect(edit.locator("input[name=label]")).toHaveValue(LABEL);
    await expect(edit.locator("input[data-instant=startsAt]")).toHaveValue("2031-06-01T18:00");
    await edit.locator("input[name=notes]").fill("rescheduled");
    await edit.locator("input[data-instant=startsAt]").fill("2031-06-02T19:30");
    await send(page, edit);

    await page.goto("/ops/schedule");
    await expect(row(page, LABEL)).toHaveCount(1); // edited, not duplicated
    await expect(row(page, LABEL)).toContainText("rescheduled");
    await expect(row(page, LABEL)).not.toContainText("first version");

    // Delete asks first; on success the row (and its status panel) disappears from the table.
    const del = row(page, LABEL).locator(".cmd-form:has(input[name=__type][value='competition.schedule_delete'])");
    const submit = del.locator("button[type=submit]");
    await submit.click();
    await expect(submit).toContainText(/^Confirm:/);
    await submit.click();
    await expect(row(page, LABEL)).toHaveCount(0, { timeout: 25_000 });
    await page.goto("/ops/schedule");
    await expect(row(page, LABEL)).toHaveCount(0);
  });
});
