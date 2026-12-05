// Renders docs/design/previews/home-layouts/*.html to PNGs and measures, for every device frame, whether the
// "Add a card" element ends inside the Home viewport (between the status bar and the bottom navigation).
const { chromium } = require('playwright');
const path = require('path');
const fs = require('fs');
const dir = path.resolve(__dirname, '..', 'home-layouts');
(async () => {
  const names = JSON.parse(fs.readFileSync(path.join(dir, 'meta.json'), 'utf8'));
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 2400, height: 1100 }, deviceScaleFactor: 1.5 });
  const results = {};
  for (const n of names) {
    await page.goto('file://' + path.join(dir, n + '.html'));
    await page.waitForTimeout(250);
    const info = await page.evaluate(() => {
      const out = [];
      document.querySelectorAll('.device').forEach((d) => {
        const vp = d.querySelector('.vp').getBoundingClientRect();
        const content = d.querySelector('.content');
        const add = d.querySelector('[data-add]');
        const cb = content.getBoundingClientRect();
        const rec = {
          layout: d.dataset.layout, vp: d.dataset.vp, status: +d.dataset.status, inset: +d.dataset.inset, double: d.dataset.double === '1', nav: d.dataset.nav, state: d.dataset.state,
          viewportHeight: +vp.height.toFixed(1), contentHeight: +cb.height.toFixed(1),
          addBottom: add ? +(add.getBoundingClientRect().bottom - vp.top).toFixed(1) : null,
          addTop: add ? +(add.getBoundingClientRect().top - vp.top).toFixed(1) : null,
        };
        rec.headroom = rec.addBottom === null ? null : +(rec.viewportHeight - rec.addBottom).toFixed(1);
        rec.overflow = +(rec.contentHeight - rec.viewportHeight).toFixed(1);
        rec.addVisible = rec.addBottom !== null && rec.addBottom <= rec.viewportHeight;
        // Without the Home-local inset fix the app shell removes another status bar and navigation inset from Home's viewport.
        rec.headroomWithoutFix = rec.double || rec.headroom === null ? rec.headroom : +(rec.headroom - rec.status - rec.inset).toFixed(1);
        out.push(rec);
        const cell = d.parentElement;
        const b = document.createElement('div');
        b.className = 'badge ' + (rec.addVisible ? 'ok' : 'no'); b.style.maxWidth = d.style.width;
        const fmt = (h) => h === null ? '' : (h >= 0 ? 'visible, ' + h + ' dp to spare' : 'below the fold by ' + (-h) + ' dp');
        if (rec.addBottom === null) b.textContent = 'Add a card is in the welcome card; content ' + (rec.overflow > 0 ? 'scrolls (+' + rec.overflow + ' dp)' : 'fits');
        else if (rec.double) b.textContent = 'As the app is today: Add a card ' + fmt(rec.headroom);
        else b.textContent = 'Add a card ' + fmt(rec.headroom) + ' | without inset fix: ' + fmt(rec.headroomWithoutFix);
        cell.insertBefore(b, d);
        if (rec.overflow > 0) { const f = document.createElement('div'); f.className = 'fade'; d.querySelector('.vp').appendChild(f); }
      });
      return out;
    });
    results[n] = info;
    const wrap = await page.$('.wrap');
    await wrap.screenshot({ path: path.join(dir, n + '.png') });
  }
  fs.writeFileSync(path.join(dir, 'visibility.json'), JSON.stringify(results, null, 1));
  await browser.close();
})();
