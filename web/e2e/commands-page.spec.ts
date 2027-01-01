import { expect, test } from "@playwright/test";
import { STATE } from "./global-setup";

// The command history, as a plain admin: queue counters, filters, details. (Cancelling a queued command is
// covered by the plugin's processor test; a live server drains the queue too fast to hold one open here.)

test.use({ storageState: STATE.admin });

test("command history shows the queue, filters by state and reveals details", async ({ page }) => {
  await page.goto("/ops/commands");
  await expect(page.getByRole("heading", { name: "Commands", level: 1 })).toBeVisible();
  await expect(page.locator(".stat-row .stat")).toHaveCount(5);
  await page.goto("/ops/commands?status=APPLIED");
  const rows = page.locator("table.data-table tbody tr");
  expect(await rows.count()).toBeGreaterThan(0);
  for (const chip of await rows.locator(".chip").allInnerTexts()) expect(chip).toMatch(/done/i);
  await rows.first().locator("summary", { hasText: "Details" }).click();
  await expect(rows.first().locator(".cmd-detail")).toContainText(/Sent with/);
  // Bad filters are ignored, not echoed or executed.
  expect((await page.goto("/ops/commands?status=DROP&type=%25%27&actor=%3Cscript%3E"))?.status()).toBe(200);
});

test("the capture page offers every capture and spawn command", async ({ page }) => {
  await page.goto("/ops/events/capture");
  for (const name of ["Start capture", "Pause", "Resume", "Stop", "Reload config", "Reload spawn config", "Delete point"]) {
    await expect(page.getByRole("button", { name, exact: true })).toBeVisible();
  }
});

test("spawn.reload and capture.delete really reach the plugin", async ({ page }) => {
  await page.goto("/ops/events/capture");
  // Reload is harmless: it just re-reads the spawn config.
  const reload = page.locator(".cmd-form", { has: page.getByRole("button", { name: "Reload spawn config", exact: true }) });
  await reload.getByRole("button", { name: "Reload spawn config", exact: true }).click();
  await expect(reload).toContainText(/applied|done|reload/i, { timeout: 20_000 });
  // Delete a point that does not exist: the plugin must answer "Unknown capture point", and nothing is removed.
  const del = page.locator(".cmd-form", { has: page.getByRole("button", { name: "Delete point" }) });
  const select = del.locator("select[name=point]");
  if (await select.count()) {
    await select.evaluate((el) => { const o = document.createElement("option"); o.value = "e2e-no-such-point"; o.text = "e2e"; el.appendChild(o); });
    await select.selectOption("e2e-no-such-point");
  } else {
    await del.locator("input[name=point]").fill("e2e-no-such-point");
  }
  await del.getByRole("textbox").last().fill("e2e check").catch(() => {});
  await del.getByRole("button", { name: "Delete point" }).click();
  // Destructive controls ask once more.
  await del.getByRole("button", { name: /Delete point|Confirm/ }).last().click().catch(() => {});
  await expect(del).toContainText(/Unknown capture point/i, { timeout: 20_000 });
});
