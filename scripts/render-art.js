// Renders assets/brand/*.svg to PNGs (logo, app icon, menu background) with Electron.
// Run: npx electron scripts/render-art.js
const { app, BrowserWindow } = require('electron');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const brand = path.join(__dirname, '..', 'assets', 'brand');
const out = path.join(brand, 'out');
let win;

async function render(svg, w, h, file) {
  win.setContentSize(w, h);
  const html = `<html><body style="margin:0;background:transparent;overflow:hidden">
    <img src="data:image/svg+xml;base64,${Buffer.from(svg).toString('base64')}" width="${w}" height="${h}" style="display:block"></body></html>`;
  const tmp = path.join(os.tmpdir(), `apsis-art-${process.pid}.html`);
  fs.writeFileSync(tmp, html);
  await win.loadFile(tmp);
  await new Promise((r) => setTimeout(r, 400));
  const img = await win.webContents.capturePage({ x: 0, y: 0, width: w, height: h });
  fs.writeFileSync(file, img.resize({ width: w, height: h, quality: 'best' }).toPNG());
  console.log('wrote', path.basename(file));
}

app.disableHardwareAcceleration();
app.whenReady().then(async () => {
  try {
    win = new BrowserWindow({ width: 256, height: 256, show: false, transparent: true, frame: false, useContentSize: true,
      enableLargerThanScreen: true, webPreferences: { offscreen: true } });
    fs.mkdirSync(out, { recursive: true });
    const logo = fs.readFileSync(path.join(brand, 'logo.svg'), 'utf8');
    const logoData = 'data:image/svg+xml;base64,' + Buffer.from(logo).toString('base64');
    const icon = fs.readFileSync(path.join(brand, 'icon.svg'), 'utf8').replace('LOGO_DATA', logoData);
    await render(logo, 256, 256, path.join(out, 'logo-256.png'));
    await render(logo, 512, 512, path.join(out, 'logo-512.png'));
    await render(icon, 1024, 1024, path.join(out, 'icon-1024.png'));
    await render(fs.readFileSync(path.join(brand, 'background.svg'), 'utf8'), 1920, 1080, path.join(out, 'background.png'));
    // Bedrock's main menu title (same size as the game's own) and pack icon
    const bed = path.join(__dirname, '..', 'src', 'launcher', 'bedrock');
    await render(fs.readFileSync(path.join(brand, 'title.svg'), 'utf8').replace('LOGO_DATA', logoData), 1937, 333, path.join(bed, 'title.png'));
    await render(logo, 128, 128, path.join(bed, 'pack_icon.png'));
  } catch (e) {
    console.error('RENDER FAILED', String(e).slice(0, 300));
    process.exitCode = 1;
  }
  app.quit();
});
