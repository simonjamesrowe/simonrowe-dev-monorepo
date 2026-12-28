// Renders index.html to frontend/public/videos/coparent-join.mp4 with its poster and the email's picture.
// Needs ffmpeg and the frontend's dev dependencies (Playwright). From the repository root:
//   node docs/videos/coparent-join/render.mjs            all three
//   node docs/videos/coparent-join/render.mjs 5 20 41    only those seconds, as stills in .context/tmp
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { mkdirSync } from 'node:fs';
import { createRequire } from 'node:module';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = fileURLToPath(new URL('../../../', import.meta.url));
const { chromium } = createRequire(`${root}frontend/package.json`)('@playwright/test');
const FPS = 30;
const stills = process.argv.slice(2).map(Number);

const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 1080, height: 1350 } });
await page.goto(pathToFileURL(fileURLToPath(new URL('index.html', import.meta.url))).href);
await page.evaluate(() => window.ready);
const shot = async (seconds, options) => {
  await page.evaluate((ms) => window.seek(ms), seconds * 1000);
  return page.screenshot(options);
};

if (stills.length > 0) {
  mkdirSync(`${root}.context/tmp/join`, { recursive: true });
  for (const second of stills) await shot(second, { path: `${root}.context/tmp/join/${second}.png` });
} else {
  const out = `${root}frontend/public/videos`;
  mkdirSync(out, { recursive: true });
  // yuv420p and faststart: what an iPhone needs to play it, and to start before it has it all.
  const ffmpeg = spawn('ffmpeg', ['-y', '-loglevel', 'error', '-f', 'image2pipe', '-framerate', `${FPS}`,
    '-c:v', 'mjpeg', '-i', '-', '-vf', 'scale=864:1080:flags=lanczos:out_color_matrix=bt709:out_range=tv,format=yuv420p',
    '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709', '-color_range', 'tv',
    '-c:v', 'libx264', '-crf', '23', '-preset', 'slow', '-movflags', '+faststart', `${out}/coparent-join.mp4`],
  { stdio: ['pipe', 'inherit', 'inherit'] });
  const closed = new Promise((resolve, reject) => {
    ffmpeg.on('error', reject);
    ffmpeg.on('close', (code) => (code === 0 ? resolve() : reject(new Error(`ffmpeg exited ${code}`))));
  });
  const frames = (await page.evaluate(() => window.DURATION)) * FPS;
  for (let frame = 0; frame < frames; frame += 1) {
    const image = await shot(frame / FPS, { type: 'jpeg', quality: 95 });
    if (!ffmpeg.stdin.write(image)) await Promise.race([once(ffmpeg.stdin, 'drain'), closed]);
  }
  ffmpeg.stdin.end();
  await closed;
  await shot(3, { path: `${out}/coparent-join-poster.jpg`, type: 'jpeg', quality: 82 });
  await page.evaluate(() => { document.getElementById('play').style.display = 'flex'; });
  await shot(3, { path: `${out}/coparent-join-email.jpg`, type: 'jpeg', quality: 82, clip: { x: 0, y: 0, width: 1080, height: 1110 } });
}
await browser.close();
