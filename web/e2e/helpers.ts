import { expect, type Page } from "@playwright/test";
import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

/** Dev-fixture password (never a real account's). Set LARP_FIXTURE_PASSWORD for the run. */
export function fixturePassword(): string {
  const p = process.env.LARP_FIXTURE_PASSWORD;
  if (!p) throw new Error("Set LARP_FIXTURE_PASSWORD to the dev fixture password (see documentation dev fixtures).");
  return p;
}

/** Where the plugin writes emails when LARPSMP_EMAIL_MODE=sink (dev only). */
export const MAIL_SINK = process.env.LARP_MAIL_SINK
  ?? fileURLToPath(new URL("../../dev-server/plugins/MoneyEvent/mail-sink/", import.meta.url));

export async function signIn(page: Page, user: string, password = fixturePassword()) {
  await page.goto("/login");
  await page.fill("#identifier", user);
  await page.fill("#password", password);
  await Promise.all([
    page.waitForURL((u) => !u.pathname.startsWith("/login"), { timeout: 15_000 }),
    page.getByRole("button", { name: "Sign in" }).click(),
  ]);
}

/** Wait for a sink email to the fixture address of `user` newer than `since`; return its code. */
export async function codeFromSink(user: string, since: number, timeoutMs = 20_000): Promise<string> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    // Newest first, and only files written after the request: never an older, stale code.
    const files = readdirSync(MAIL_SINK)
      .map((f) => join(MAIL_SINK, f))
      .map((path) => ({ path, at: statSync(path).mtimeMs }))
      .filter((f) => f.at >= since - 250)
      .sort((a, b) => b.at - a.at);
    for (const { path } of files) {
      const body = readFileSync(path, "utf8");
      if (!body.includes(`fixture+${user}@`)) continue;
      const code = body.match(/Your code: (\d{6})/)?.[1];
      if (code) return code;
    }
    await new Promise((r) => setTimeout(r, 400));
  }
  throw new Error(`No admin code for ${user} arrived in ${MAIL_SINK}. Is Paper running with LARPSMP_EMAIL_MODE=sink?`);
}

/**
 * Step-up (optional per-action verification) through the plugin: a fresh emailed code, valid for 30 minutes.
 * Submits one wrong code first and expects it refused.
 */
export async function stepUp(page: Page, user: string) {
  await page.goto("/ops/verify");
  const since = Date.now();
  await page.getByRole("button", { name: /email me a code/i }).click();
  const code = await codeFromSink(user, since);
  const wrong = code === "000000" ? "111111" : "000000";
  await page.fill("#mfa-code", wrong);
  await page.getByRole("button", { name: "Verify" }).click();
  await expect(page.locator(".callout--error")).toContainText(/did not work|incorrect|invalid|attempt/i, { timeout: 20_000 });
  await expect(page).toHaveURL(/\/ops\/verify/);
  await page.fill("#mfa-code", code);
  await Promise.all([
    page.waitForURL((u) => u.pathname === "/ops", { timeout: 20_000 }),
    page.getByRole("button", { name: "Verify" }).click(),
  ]);
}
