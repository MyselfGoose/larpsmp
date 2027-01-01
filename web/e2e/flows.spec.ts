import { expect, test } from "@playwright/test";
import { STATE } from "./global-setup";
import { fixturePassword, signIn } from "./helpers";

test.describe("sign-in", () => {
  test("wrong password is refused with a generic message", async ({ page }) => {
    await page.goto("/login");
    await page.fill("#identifier", "nia"); // never signed in by other tests
    await page.fill("#password", "definitely-wrong-password");
    await page.getByRole("button", { name: "Sign in" }).click();
    await expect(page.locator(".callout--error, [role=alert]").filter({ hasText: /incorrect|too many login attempts/i }).first()).toBeVisible();
    await expect(page).toHaveURL(/\/login/);
  });

  test("unknown user gets the same message as a wrong password", async ({ page }) => {
    await page.goto("/login");
    await page.fill("#identifier", "no_such_player_zz");
    await page.fill("#password", "whatever-password");
    await page.getByRole("button", { name: "Sign in" }).click();
    await expect(page.locator(".callout--error, [role=alert]").filter({ hasText: /incorrect|too many login attempts/i }).first()).toBeVisible();
  });

  test("sign in, land on the portal, sign out, and the old cookie is dead", async ({ page, context }) => {
    await signIn(page, "sol", fixturePassword()); // sol is only used here
    await expect(page).toHaveURL(/\/me$/);
    const before = (await context.cookies()).find((c) => c.name.includes("larp_session"));
    expect(before).toBeTruthy();
    expect(before!.httpOnly).toBe(true);
    expect(before!.sameSite).toBe("Lax");
    await page.getByRole("button", { name: "Sign out" }).click();
    await expect(page).toHaveURL(/\/(login)?$/);
    // Replaying the old cookie must not get back in.
    await context.addCookies([{ ...before!, expires: -1 }]);
    await page.goto("/me");
    await expect(page).toHaveURL(/\/login/);
  });
});

test.describe("web → plugin commands", () => {
  test.use({ storageState: STATE.verified });

  test("a verified admin's command is applied by the plugin and audited", async ({ page }) => {
    await page.goto("/ops/economy");
    // Re-send kill money's CURRENT state: a real round trip through the plugin that changes nothing.
    const current = (await page.locator("dl.kv div").filter({ hasText: "Kill money" }).locator("dd").textContent())?.trim().toLowerCase();
    expect(["on", "off"]).toContain(current);
    const form = page.locator(".cmd-form:has(input[name=__type][value='killmoney.global'])");
    await form.locator("select").first().selectOption(current!);
    await form.getByRole("button", { name: "Apply" }).click();
    const status = form.getByRole("status");
    await expect(status).toContainText(/done/i, { timeout: 25_000 });
    await expect(status).toContainText(new RegExp(`kill money global is now ${current}`, "i"));
    const shortId = (await status.locator("code").textContent())?.trim();
    expect(shortId).toMatch(/^[0-9a-f]{8}$/);
    // This run's command (not an older one) is in the audit log.
    await page.goto("/ops/audit?action=killmoney");
    await expect(page.locator(`[data-command-id^="${shortId}"]`)).toHaveCount(1);
  });

  test("an invalid payload never reaches the queue", async ({ page }) => {
    await page.goto("/ops/economy");
    const form = page.locator(".cmd-form:has(input[name=__type][value='killreward.set'])");
    // Strip browser-side validation to prove the server validates on its own.
    await form.locator("form").evaluate((f) => f.querySelectorAll("input,select").forEach((n) => {
      for (const a of ["required", "min", "max", "pattern", "maxlength", "inputmode"]) n.removeAttribute(a);
      if ((n as HTMLInputElement).type === "number") (n as HTMLInputElement).type = "text";
    }));
    const inputs = form.locator("form input:not([type=hidden])");
    await inputs.nth(0).fill("9");
    await inputs.nth(1).fill("-50");
    await form.getByRole("button", { name: "Set reward" }).click();
    const status = form.locator(".cmd-status, [role=status], .callout");
    await expect(status.first()).toBeVisible({ timeout: 15_000 });
    await expect(status.first()).toContainText("tier must be between 1 and 4");
    await expect(status.first()).not.toContainText(/done/i);
    await expect(status.first()).not.toContainText(/[0-9a-f]{8}/); // no command id: refused before queueing
  });
});
