// Renders the logo SVGs in this folder to PNGs (needs Playwright with Chromium).
//   node render_png.js
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

const jobs = [];
for (const t of ['light', 'dark']) {
  jobs.push([`wordmark-${t}.svg`, 1920, 480]);
  jobs.push([`wordmark-${t}-transparent.svg`, 1920, 480]);
  // 48 px of the worn icon goes into the Windows .ico; the 256 px small icon is the window icon.
  for (const s of [1024, 512, 256, 48]) jobs.push([`icon-${t}.svg`, s, s]);
  for (const s of [256, 48, 32, 24, 16]) jobs.push([`icon-small-${t}.svg`, s, s]);
}

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage();
  fs.mkdirSync(path.join(__dirname, 'png'), { recursive: true });
  for (const [file, w, h] of jobs) {
    const svg = fs.readFileSync(path.join(__dirname, file), 'utf8');
    await page.setViewportSize({ width: w, height: h });
    await page.setContent(`<html><body style="margin:0;background:transparent">
      <img src="data:image/svg+xml;base64,${Buffer.from(svg).toString('base64')}" width="${w}" height="${h}" style="display:block"></body></html>`);
    await page.waitForTimeout(100);
    const out = file.replace('.svg', `-${w}.png`);
    await page.screenshot({ path: path.join(__dirname, 'png', out), omitBackground: true });
  }
  await browser.close();
})();
