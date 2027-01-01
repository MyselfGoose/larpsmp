import { expect, test, type Page } from "@playwright/test";
import { STATE } from "./global-setup";

// The captain bidder form only exists while an auction session is open, so this test opens one as a
// verified admin, registers a bidder as the Red captain (rex) through the portal, checks the admin
// console sees it, then ends the session again. A real round trip through the plugin.

async function runForm(page: Page, type: string, opts: { select?: Record<string, string>; confirm?: boolean } = {}) {
  const form = page.locator(`.cmd-form:has(input[name=__type][value='${type}'])`);
  for (const [name, value] of Object.entries(opts.select ?? {})) await form.locator(`select[name=${name}]`).selectOption(value);
  const submit = form.locator("button[type=submit]");
  await submit.click();
  if (opts.confirm) {
    await expect(submit).toContainText(/^Confirm:/);
    await submit.click();
  }
  const status = form.getByRole("status");
  await expect(status).toContainText(/done|rejected|failed/i, { timeout: 25_000 });
  return status;
}

test("captain registers an auction bidder from the portal while an admin runs the session", async ({ browser, baseURL }) => {
  const admin = await (await browser.newContext({ storageState: STATE.verified, baseURL })).newPage();
  const captain = await (await browser.newContext({ storageState: STATE.captain, baseURL })).newPage();
  try {
    // Nothing open yet: the captain is told so rather than shown a dead form.
    await captain.goto("/me");
    await expect(captain.getByText("No auction is open")).toBeVisible();

    await admin.goto("/ops/events/auction");
    expect(await (await runForm(admin, "auction.session_start")).innerText()).toMatch(/done/i);

    await captain.goto("/me");
    const bidder = captain.locator(".cmd-form:has(input[name=__type][value='captain.auction_rep'])");
    await expect(bidder).toBeVisible();
    await expect(bidder.locator("select[name=player] option")).toContainText(["rex"]); // teammates only
    const options = await bidder.locator("select[name=player] option").allInnerTexts();
    expect(options).not.toContain("tom"); // a Blue player is never offered to the Red captain
    expect(await (await runForm(captain, "captain.auction_rep", { select: { player: "juno" } })).innerText()).toMatch(/done/i);

    await captain.reload();
    await expect(captain.getByText("Bidding for your team")).toContainText("juno");

    await admin.goto("/ops/events/auction");
    await expect(admin.getByText("juno").first()).toBeVisible();
  } finally {
    // Leave the dev server with no auction session open whatever happened.
    await admin.goto("/ops/events/auction");
    await runForm(admin, "auction.session_end", { confirm: true }).catch(() => {});
    await admin.context().close();
    await captain.context().close();
  }
});
