// Renders home/home-b1-concept.html to PNGs (one per section) with Playwright/Chromium.
const { chromium } = require('playwright');
const path = require('path');
const fs = require('fs');
const dir = path.resolve(__dirname, '..', 'home');
(async () => {
  const ids = JSON.parse(fs.readFileSync(path.join(dir, 'sections.json'), 'utf8'));
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1780, height: 1000 }, deviceScaleFactor: 1 });
  await page.goto('file://' + path.join(dir, 'home-b1-concept.html'));
  await page.waitForTimeout(400);
  for (const id of ids) await (await page.$('#' + id)).screenshot({ path: path.join(dir, id + '.png') });
  await browser.close();
})();
