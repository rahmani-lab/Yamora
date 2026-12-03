// Renders (1) the PNG exports listed in export-manifest.json and (2) the review sheet PNGs with Playwright/Chromium.
//   node docs/brand/previews/tools/render.js        then:  python3 docs/brand/previews/tools/finalize_pngs.py
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const root = path.resolve(__dirname, '..');            // docs/brand/previews
const brand = path.resolve(root, '..');                // docs/brand
const names = {
  s1: '01-wordmark-lockup-cropped', s2: '02-brand-symbol-concept-a', s2h: '03-historical-alternatives',
  s3: '04-android-launcher-and-themed', s4: '05-notification-icon', s5: '06-system-splash',
  s6: '07-store-icons-and-favicon', s7: '08-clear-space-and-minimum-size', s8: '09-github-social-preview',
  s9: '10-home-header-mockup', s10: '11-welcome-and-about-mockup',
};
(async () => {
  const browser = await chromium.launch();
  // 1) asset exports
  const items = JSON.parse(fs.readFileSync(path.join(__dirname, 'export-manifest.json'), 'utf8'));
  for (const it of items) {
    const page = await browser.newPage({ viewport: { width: it.w, height: it.h }, deviceScaleFactor: 1 });
    const src = path.join(brand, it.src);
    // Navigate straight to the file (an about:blank page cannot load file:// images). A standalone SVG with only
    // a viewBox fills the viewport, which is exactly it.w x it.h.
    await page.goto('file://' + src);
    await page.waitForTimeout(100);
    const out = path.join(brand, it.out);
    fs.mkdirSync(path.dirname(out), { recursive: true });
    await page.screenshot({ path: out, type: 'png', omitBackground: !it.opaque, clip: { x: 0, y: 0, width: it.w, height: it.h } });
    await page.close();
  }
  // 2) review sheet
  const page = await browser.newPage({ viewport: { width: 1560, height: 900 }, deviceScaleFactor: 1 });
  await page.goto('file://' + path.join(root, 'review-sheet.html'));
  await page.waitForTimeout(300);
  await page.screenshot({ path: path.join(root, 'yamora-brand-review-sheet.png'), fullPage: true });
  for (const [id, name] of Object.entries(names)) {
    await (await page.$('#' + id)).screenshot({ path: path.join(root, name + '.png') });
  }
  await browser.close();
})();
