// Dev tool: per page and width, report horizontal overflow, console/page errors and axe violations.
// Usage: node scripts/page-audit.mjs <baseUrl> <path[,path...]> [widths] [storageState]
import { chromium } from "@playwright/test";
import { existsSync, readdirSync, readFileSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
import { createRequire } from "node:module";

const [base, pathsArg, widthsArg = "390,768,1280,1440", state] = process.argv.slice(2);
const cache = join(homedir(), ".cache/ms-playwright");
const dir = readdirSync(cache).filter((d) => /^chromium-\d+$/.test(d)).sort().pop();
const browser = await chromium.launch({ executablePath: process.env.PW_CHROMIUM ?? join(cache, dir, "chrome-linux64/chrome") });
const context = await browser.newContext(state && existsSync(state) ? { storageState: state } : {});
const axeSrc = readFileSync(createRequire(import.meta.url).resolve("axe-core/axe.min.js"), "utf8");
let problems = 0;
for (const path of pathsArg.split(",")) {
  for (const w of widthsArg.split(",").map(Number)) {
    const page = await context.newPage();
    const errs = [];
    page.on("console", (m) => { if (m.type() === "error") errs.push(m.text().slice(0, 160)); });
    page.on("pageerror", (e) => errs.push("pageerror: " + e.message.slice(0, 160)));
    await page.setViewportSize({ width: w, height: 900 });
    const res = await page.goto(base + path, { waitUntil: "networkidle" });
    const overflow = await page.evaluate(() => {
      const vw = document.documentElement.clientWidth;
      const out = [];
      for (const el of document.querySelectorAll("body *")) {
        const r = el.getBoundingClientRect();
        if (r.right > vw + 1 && r.width > 0 && !el.closest(".table-wrap, .subnav, .rail, .plate__mark, [data-scroll-x]")) out.push(`${el.tagName.toLowerCase()}.${[...el.classList].join(".")}`);
      }
      return { doc: document.documentElement.scrollWidth > vw + 1, els: [...new Set(out)].slice(0, 4) };
    });
    let axe = [];
    if (w === 1280 || w === 390) {
      await page.addScriptTag({ content: axeSrc });
      axe = await page.evaluate(async () => {
        // @ts-ignore
        const r = await window.axe.run(document, { runOnly: ["wcag2a", "wcag2aa", "wcag21aa"], exclude: [["nextjs-portal"]] });
        return r.violations.map((v) => `${v.id}(${v.nodes.length}): ${v.nodes[0]?.target.join(" ")}`);
      });
    }
    const bad = res?.status() !== 200 || overflow.doc || overflow.els.length || errs.length || axe.length;
    if (bad) {
      problems++;
      console.log(`✗ ${path} @${w} status=${res?.status()}${overflow.doc ? " DOC-OVERFLOW" : ""}`);
      for (const e of overflow.els) console.log(`    overflow ${e}`);
      for (const e of errs) console.log(`    console ${e}`);
      for (const a of axe) console.log(`    axe ${a}`);
    }
    await page.close();
  }
}
await browser.close();
console.log(problems ? `${problems} page/width combos with problems` : "all clean");
