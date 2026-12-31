// Dev-only: sign in as a FIXTURE account and save a Playwright storage state for screenshots/e2e.
// Usage: LARP_FIXTURE_PASSWORD=... node scripts/auth-state.mjs <user> <out.json> [baseUrl] [--elevate]
// --elevate runs the real MFA flow: requests a code from the plugin and reads it from the dev mail
// sink (LARPSMP_EMAIL_MODE=sink). There is no bypass; without a running plugin this fails.
import { chromium } from "@playwright/test";
import { readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";

const [user, out, base = "http://localhost:3000", flag] = process.argv.slice(2);
const password = process.env.LARP_FIXTURE_PASSWORD;
if (!user || !out || !password) {
  console.error("usage: LARP_FIXTURE_PASSWORD=... node scripts/auth-state.mjs <user> <out.json> [baseUrl] [--elevate]");
  process.exit(2);
}
if (!/^https?:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(base)) {
  console.error("refusing: fixture sign-in is for a local dev server only");
  process.exit(2);
}
const SINK = new URL("../../dev-server/plugins/MoneyEvent/mail-sink/", import.meta.url).pathname;
const exe = process.env.PW_CHROME ?? `${process.env.HOME}/.cache/ms-playwright/chromium-1255/chrome-linux64/chrome`;

const browser = await chromium.launch({ executablePath: exe });
const page = await (await browser.newContext()).newPage();
await page.goto(`${base}/login`);
await page.fill("#identifier", user);
await page.fill("#password", password);
await Promise.all([page.waitForURL((u) => !u.pathname.startsWith("/login"), { timeout: 15000 }), page.click('button[type="submit"]')]);

try {
if (flag === "--elevate") {
  const since = Date.now();
  await page.goto(`${base}/ops/elevate`);
  await page.getByRole("button", { name: /email me a code/i }).click();
  let code = null;
  for (let i = 0; i < 40 && !code; i++) {
    await new Promise((r) => setTimeout(r, 500));
    const files = readdirSync(SINK).map((f) => join(SINK, f)).filter((f) => statSync(f).mtimeMs >= since - 1000);
    for (const f of files) {
      const body = readFileSync(f, "utf8");
      if (body.includes(`fixture+${user}@`) || body.toLowerCase().includes(`${user}@`)) code = body.match(/Your code: (\d{6})/)?.[1] ?? null;
    }
  }
  if (!code) throw new Error("no code arrived in the mail sink (is Paper running with LARPSMP_EMAIL_MODE=sink?)");
  await page.fill("#mfa-code", code);
  await Promise.all([page.waitForURL((u) => u.pathname === "/ops", { timeout: 20000 }), page.getByRole("button", { name: /verify/i }).click()]);
}
} catch (e) {
  await page.screenshot({ path: `${out}.fail.png`, fullPage: true });
  console.error(`failed at ${page.url()}: ${e.message.split("\n")[0]}`);
  await browser.close();
  process.exit(1);
}
await page.context().storageState({ path: out });
await browser.close();
console.log(`saved ${out}`);
