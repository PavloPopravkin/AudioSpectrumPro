// Draws static/og/*.png (1200 x 630) and static/touch-icon.png from the built site.
// Needs Node with Playwright and the site on a local server:  node tools/share-images.cjs http://127.0.0.1:8000
const { chromium } = require('playwright');
const path = require('path');
const base = process.argv[2], out = path.join(__dirname, '..', 'static');
const pages = {
  home: ['/', '.live-still'], spectrum: ['/spectrum-analyzer/', '#advice-svg'], levels: ['/sound-level-meter/', '.wedge svg'],
  room: ['/rt60/', '#room-svg'], gen: ['/tone-generator/', '#gen-wave'], tuner: ['/tuner/', '.strings'],
};
(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1200, height: 630 }, colorScheme: 'dark', reducedMotion: 'reduce' });
  for (const [name, [address, picture]] of Object.entries(pages)) {
    await page.goto(base + address, { waitUntil: 'load' });
    await page.evaluate(([name, picture]) => {
      const art = document.querySelector(picture);
      const field = '#111214', ink = '#f3f3f1';
      // The wave takes the color of its tone from the section around it.
      const tone = getComputedStyle(art).getPropertyValue('--c');
      document.body.replaceChildren(art);
      const title = document.createElement('p');
      title.textContent = 'Audio Spectrum Pro';
      title.style.cssText = `position:absolute;left:64px;top:48px;margin:0;font-size:96px;font-weight:500;letter-spacing:-.035em;line-height:1.1;color:${ink}`;
      document.body.append(title);
      document.body.style.cssText = `background:${field};width:1200px;height:630px;overflow:hidden;position:relative`;
      const low = name === 'levels' || name === 'gen';
      art.removeAttribute('hidden');
      art.style.cssText = `--c:${tone};position:absolute;visibility:visible;left:0;margin:0;width:1200px;inset-block:auto 0;` +
        (name === 'tuner' ? 'height:auto;bottom:24px' : `height:${low ? 330 : 400}px;bottom:${name === 'gen' ? 40 : 0}px`);
    }, [name, picture]);
    await page.evaluate(() => document.fonts.ready);
    await page.screenshot({ path: path.join(out, 'og', name + '.png') });
  }
  await page.setViewportSize({ width: 180, height: 180 });
  await page.goto(base + '/404.html');
  // The icon on a home screen is the icon of the app.
  const icon = require('fs').readFileSync(path.join(__dirname, '../../../AudioSpectrumPro/Assets.xcassets/AppIcon.appiconset/AppIcon.png'), 'base64');
  await page.setContent(`<body style="margin:0"><img src="data:image/png;base64,${icon}" width="180" height="180" style="display:block"></body>`, { waitUntil: 'networkidle' });
  await page.screenshot({ path: path.join(out, 'touch-icon.png') });
  await browser.close();
})();
