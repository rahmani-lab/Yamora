// Renders review-sheet.html to PNGs (full sheet + one per section) with Playwright/Chromium.
const { chromium } = require('playwright');
const path = require('path');
const root = path.resolve(__dirname, '..');
const names = { a1: '01-five-palettes', a2: '02-indigo-mist-four-surfaces', a3: '03-typography-and-spacing', a4: '04-foundation-components', a5: '05-conceptual-home-superseded', a6: '06-conceptual-about-superseded' };
(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1580, height: 900 }, deviceScaleFactor: 1 });
  await page.goto('file://' + path.join(root, 'review-sheet.html'));
  await page.waitForTimeout(300);
  await page.screenshot({ path: path.join(root, 'yamora-phase-a-review-sheet.png'), fullPage: true });
  for (const [id, name] of Object.entries(names)) {
    await (await page.$('#' + id)).screenshot({ path: path.join(root, name + '.png') });
  }
  await browser.close();
})();
