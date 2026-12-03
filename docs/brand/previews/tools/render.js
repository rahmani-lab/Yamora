// Renders review-sheet.html to PNGs (full sheet + one per section) with Playwright/Chromium.
//   node docs/brand/previews/tools/render.js
const { chromium } = require('playwright');
const path = require('path');
const root = path.resolve(__dirname, '..');
const names = {
  s1: '01-wordmark-and-lockup', s2: '02-symbol-concepts', s3: '03-adaptive-icon-masks-and-themed',
  s4: '04-notification-icon', s5: '05-system-splash', s6: '06-store-icons-and-favicon',
  s7: '07-clear-space-and-minimum-size', s8: '08-github-social-preview', s9: '09-home-header-mockup',
  s10: '10-welcome-and-about-mockup',
};
(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1560, height: 900 }, deviceScaleFactor: 1 });
  await page.goto('file://' + path.join(root, 'review-sheet.html'));
  await page.waitForTimeout(300);
  await page.screenshot({ path: path.join(root, 'yamora-brand-review-sheet.png'), fullPage: true });
  for (const [id, name] of Object.entries(names)) {
    await (await page.$('#' + id)).screenshot({ path: path.join(root, name + '.png') });
  }
  await browser.close();
})();
