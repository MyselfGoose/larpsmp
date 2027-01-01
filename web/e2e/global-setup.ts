import { chromium, type FullConfig } from "@playwright/test";
import { existsSync, mkdirSync } from "node:fs";
import { stepUp, signIn } from "./helpers";

export const STATE = {
  captain: "e2e/.auth/captain.json", // rex: Red captain, competitor
  member: "e2e/.auth/member.json", // tom: Blue competitor, not captain
  admin: "e2e/.auth/admin.json", // ana: admin, signed in with no email code (the normal case)
  verified: "e2e/.auth/verified.json", // ana: admin with a fresh step-up (real plugin-issued email code, 30 min)
} as const;

export default async function globalSetup(config: FullConfig) {
  const baseURL = config.projects[0]!.use.baseURL!;
  // Public-only runs (e.g. against `next start`): E2E_SKIP_AUTH=1 npx playwright test e2e/public.spec.ts
  if (process.env.E2E_SKIP_AUTH === "1") return;
  const live = await fetch(`${baseURL}/api/live`).then((r) => r.json()).catch(() => null);
  if (!live || live.state === "offline") {
    throw new Error("The plugin is offline (no fresh heartbeat). Start Paper with LARPSMP_EMAIL_MODE=sink before running e2e.");
  }
  mkdirSync("e2e/.auth", { recursive: true });
  const browser = await chromium.launch(config.projects[0]!.use.launchOptions);

  // Step-up codes are capped at 6 per hour per account: reuse a session that is still inside its
  // 30-minute step-up window unless a fresh run (which also checks a wrong code is refused) is requested.
  let reuseVerified = false;
  if (process.env.E2E_FRESH_MFA !== "1" && existsSync(STATE.verified)) {
    const ctx = await browser.newContext({ baseURL, storageState: STATE.verified });
    const page = await ctx.newPage();
    await page.goto("/ops").catch(() => {});
    reuseVerified = page.url().endsWith("/ops") && /Verified for sensitive actions/.test((await page.locator(".console__status").textContent().catch(() => "")) ?? "");
    await ctx.close();
  }

  for (const [user, path, mfa] of [["rex", STATE.captain, false], ["tom", STATE.member, false], ["ana", STATE.admin, false], ["ana", STATE.verified, true]] as const) {
    if (mfa && reuseVerified) continue;
    const context = await browser.newContext({ baseURL });
    const page = await context.newPage();
    await signIn(page, user);
    if (mfa) await stepUp(page, user);
    await context.storageState({ path });
    await context.close();
  }
  await browser.close();
}
