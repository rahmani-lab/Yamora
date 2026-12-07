// Renders docs/design/previews/decks/decks-concepts.html to one PNG per device frame (Playwright / Chromium).
const { chromium } = require('playwright');
const path = require('path');
const fs = require('fs');
const dir = path.resolve(__dirname, '..', 'decks');
(async () => {
  const ids = JSON.parse(fs.readFileSync(path.join(dir, 'meta.json'), 'utf8'));
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 2400, height: 1200 }, deviceScaleFactor: 1.5 });
  await page.goto('file://' + path.join(dir, 'decks-concepts.html'));
  await page.waitForTimeout(500);
  await page.evaluate(() => {
    document.querySelectorAll('.device').forEach((d) => {
      const vp = d.querySelector('.vp'), c = d.querySelector('.content');
      if (c.getBoundingClientRect().height > vp.getBoundingClientRect().height + 1) { const f = document.createElement('div'); f.className = 'fade'; vp.appendChild(f); }
    });
  });
  const report = {};
  for (const id of ids) {
    const el = await page.$('#' + id);
    report[id] = await el.evaluate((d) => ({ contentHeight: d.querySelector('.content').getBoundingClientRect().height, viewportHeight: d.querySelector('.vp').getBoundingClientRect().height }));
    await el.screenshot({ path: path.join(dir, id + '.png') });
  }
  fs.writeFileSync(path.join(dir, 'fit.json'), JSON.stringify(report, null, 1));
  await browser.close();
})();
