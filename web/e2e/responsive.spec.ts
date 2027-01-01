import { expect, test } from "@playwright/test";

// Layout guard: no page scrolls sideways at phone width (tables scroll inside their own wrapper).
for (const width of [360, 390, 768]) {
  test.describe(`at ${width}px`, () => {
    test.use({ viewport: { width, height: 800 } });
    for (const path of ["/", "/leaderboards/teams", "/players", "/teams", "/teams/red", "/activity", "/events", "/updates", "/login"]) {
      test(`${path} has no horizontal scroll`, async ({ page }) => {
        await page.goto(path);
        const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
        expect(overflow).toBeLessThanOrEqual(1);
      });
    }
  });
}
