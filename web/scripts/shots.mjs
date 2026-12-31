// Batch screenshots: node scripts/shots.mjs <outDir> <baseUrl> <path[,path...]> [widths] [storageState]
// Dev tool only. Uses the locally cached Chromium (no browser download).
import { chromium } from "@playwright/test";
import { existsSync, mkdirSync, readdirSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";

const [outDir, base, pathsArg, widthsArg = "390,768,1280,1440", state] = process.argv.slice(2);
const cache = join(homedir(), ".cache/ms-playwright");
const dir = readdirSync(cache).filter((d) => /^chromium-\d+$/.test(d)).sort().pop();
const executablePath = process.env.PW_CHROMIUM ?? join(cache, dir, "chrome-linux64/chrome");
mkdirSync(outDir, { recursive: true });
const browser = await chromium.launch({ executablePath });
const context = await browser.newContext(state && existsSync(state) ? { storageState: state } : {});
const page = await context.newPage();
for (const path of pathsArg.split(",")) {
  for (const w of widthsArg.split(",").map(Number)) {
    await page.setViewportSize({ width: w, height: w < 500 ? 844 : 900 });
    await page.goto(base + path, { waitUntil: "networkidle" });
    await page.waitForTimeout(300);
    const name = (path === "/" ? "home" : path.replace(/^\//, "").replace(/[/?=&]/g, "_")) + `-${w}.png`;
    await page.screenshot({ path: join(outDir, name), fullPage: true });
    console.log(join(outDir, name));
  }
}
await browser.close();
