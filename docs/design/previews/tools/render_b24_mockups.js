// Renders docs/design/previews/b24/b24-mockups.html: one PNG per frame, and one contact sheet per scenario (Playwright / Chromium).
const { chromium } = require('playwright');
const path = require('path');
const fs = require('fs');
const dir = path.resolve(__dirname, '..', 'b24');
(async () => {
  const meta = JSON.parse(fs.readFileSync(path.join(dir, 'meta.json'), 'utf8'));
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1900, height: 1200 }, deviceScaleFactor: 2 });
  await page.goto('file://' + path.join(dir, 'b24-mockups.html'));
  await page.waitForTimeout(500);
  const fit = await page.evaluate(() => {
    const out = {};
    document.querySelectorAll('.device').forEach((d) => {
      const vp = d.querySelector('.vp'), c = d.querySelector('.content');
      const over = c.getBoundingClientRect().height > vp.getBoundingClientRect().height + 1;
      if (over) { const f = document.createElement('div'); f.className = 'fade'; vp.appendChild(f); }
      out[d.id] = { contentHeight: Math.round(c.getBoundingClientRect().height), viewportHeight: Math.round(vp.getBoundingClientRect().height), scrolls: over };
    });
    return out;
  });
  for (const m of meta) await (await page.$('#' + m.id)).screenshot({ path: path.join(dir, m.id + '.png') });
  for (const scn of [...new Set(meta.map((m) => m.scenario))]) {
    await page.evaluate((s) => document.querySelectorAll('.cell').forEach((c) => { c.style.display = c.dataset.scn === s ? 'inline-flex' : 'none'; }), scn);
    await page.screenshot({ path: path.join(dir, 'sheet-' + scn + '.png'), fullPage: true });
  }
  fs.writeFileSync(path.join(dir, 'fit.json'), JSON.stringify(fit, null, 1));
  await browser.close();
})();
