import { defineConfig } from "@playwright/test";
import { existsSync, readdirSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";

// End-to-end tests against a LOCAL dev stack (Next + Paper plugin + Postgres with dev fixtures).
// Never point this at a server holding real competition data: some tests send real commands.
const baseURL = process.env.E2E_BASE_URL ?? "http://localhost:3000";
if (!/^https?:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(baseURL)) {
  throw new Error(`E2E_BASE_URL must be a local dev server, got ${baseURL}`);
}

// Reuse an already-downloaded Chromium (no browser download in this project).
function chromiumPath(): string | undefined {
  if (process.env.PW_CHROMIUM) return process.env.PW_CHROMIUM;
  const cache = join(homedir(), ".cache/ms-playwright");
  if (!existsSync(cache)) return undefined;
  const dir = readdirSync(cache).filter((d) => /^chromium-\d+$/.test(d)).sort().pop();
  return dir ? join(cache, dir, "chrome-linux64/chrome") : undefined;
}

export default defineConfig({
  testDir: "./e2e",
  globalSetup: "./e2e/global-setup.ts",
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 45_000,
  reporter: [["list"]],
  use: {
    baseURL,
    launchOptions: { executablePath: chromiumPath() },
    trace: "retain-on-failure",
  },
});
