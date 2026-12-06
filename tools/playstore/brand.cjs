// Google Play brand images from the app icon's design (the sprout "m", see
// app/src/main/res/drawable/ic_launcher_*.xml): the 512x512 icon and the 1024x500 feature graphic
// in Spanish and English, written into fastlane/metadata/android/<locale>/images/.
//
// Usage: node tools/playstore/brand.cjs
// Needs Playwright (source ~/lab/calamares00/.tools/playwright/env.sh and NODE_PATH to its node_modules).
const { chromium } = require('playwright');
const path = require('node:path');

const root = path.resolve(__dirname, '../..');
// Same colours as res/values/colors.xml.
const START = '#3C9A6D', END = '#1F6B4A', CREAM = '#F7F8F4', LEAF = '#D9F27A';
const MARK = (cream, leaf) =>
  '<path fill="none" stroke="' + cream + '" stroke-width="12" stroke-linecap="butt" stroke-linejoin="round" d="M28 82V58a13 13 0 0 1 26 0V82M54 58a13 13 0 0 1 26 0V82M28 58V46"/>' +
  '<path fill="' + leaf + '" d="M80 44C80 32 86 25 96 24C96 35 91 42 80 44Z"/>';
const GRADIENT = '<linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="' + START + '"/><stop offset="1" stop-color="' + END + '"/></linearGradient>';

// Play masks the icon itself: a full square, the mark as on the launcher (scaled into the safe zone and a little larger).
const icon = '<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 108 108"><defs>' + GRADIENT + '</defs>' +
  '<rect width="108" height="108" fill="url(#g)"/><g transform="translate(54 54) scale(0.82) translate(-59 -53)">' + MARK(CREAM, LEAF) + '</g></svg>';

const feature = (line1, line2) => `<!doctype html><html><head><meta charset="utf-8"><style>
  body { margin: 0; width: 1024px; height: 500px; overflow: hidden; font-family: "DejaVu Sans", sans-serif;
         background: linear-gradient(135deg, ${START}, ${END}); position: relative; color: ${CREAM}; }
  .blob { position: absolute; border-radius: 50%; background: rgb(255 255 255 / 7%); }
  .tile { position: absolute; left: 96px; top: 110px; width: 280px; height: 280px; border-radius: 64px; background: rgb(255 255 255 / 12%); }
  .text { position: absolute; left: 444px; top: 118px; }
  .name { font-size: 112px; font-weight: 700; letter-spacing: -2px; line-height: 1; }
  .line { font-size: 34px; line-height: 1.35; margin-top: 26px; opacity: .9; }
</style></head><body>
  <div class="blob" style="width:380px;height:380px;right:-70px;top:-110px"></div>
  <div class="blob" style="width:280px;height:280px;right:-90px;bottom:-140px"></div>
  <div class="tile"><svg width="280" height="280" viewBox="0 0 108 108"><g transform="translate(54 54) scale(0.8) translate(-59 -53)">${MARK(CREAM, LEAF)}</g></svg></div>
  <div class="text"><div class="name">Miga</div><div class="line">${line1}<br>${line2}</div></div>
</body></html>`;

(async () => {
const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 512, height: 512 } });
await page.setContent('<html><body style="margin:0">' + icon + '</body></html>');
for (const locale of ['es-ES', 'en-US']) {
  await page.screenshot({ path: path.join(root, 'fastlane/metadata/android', locale, 'images/icon.png'), clip: { x: 0, y: 0, width: 512, height: 512 } });
}
await page.setViewportSize({ width: 1024, height: 500 });
for (const [locale, l1, l2] of [['es-ES', 'Tu recetario familiar', 'y tu lista de la compra'], ['en-US', 'Your family recipe book', 'and shopping list']]) {
  await page.setContent(feature(l1, l2));
  await page.screenshot({ path: path.join(root, 'fastlane/metadata/android', locale, 'images/featureGraphic.png') });
}
await browser.close();
console.log('Written icon.png and featureGraphic.png for es-ES and en-US');
})();
