// Renders index.html to frontend/public/videos/coparent-join.mp4 with its poster and the email's picture.
// Needs ffmpeg, the frontend's dev dependencies (Playwright) and GOOGLE_CLOUD_TTS_API_KEY for the
// voice. From the repository root, with the key in the environment:
//   node docs/videos/coparent-join/render.mjs            all three
//   node docs/videos/coparent-join/render.mjs 5 20 41    only those seconds, as stills in .context/tmp
import { execFileSync, spawn } from 'node:child_process';
import { once } from 'node:events';
import { mkdirSync, writeFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = fileURLToPath(new URL('../../../', import.meta.url));
const { chromium } = createRequire(`${root}frontend/package.json`)('@playwright/test');
const FPS = 30;
const stills = process.argv.slice(2).map(Number);

// The site's own narration voice (GOOGLE_CLOUD_TTS_VOICE_NAME's default in application.yml).
const VOICE = { languageCode: 'en-AU', name: 'en-AU-Chirp3-HD-Achird' };
const LEAD = 0.15;
const PAUSE = 0.45;
// `at` is the second of index.html's film where the line starts. A line longer than its stretch
// of film slows that stretch down to fit, so the picture never runs ahead of the voice.
const NARRATION = [
  { at: 0, say: "Invited to CoParent? Here's how to join your family. It takes about two minutes." },
  { at: 4.5, say: 'Open the invitation email on your phone, and tap the Join button.' },
  { at: 8, say: "If it opens inside Gmail, or another app, use that app's menu to open it in Safari or Chrome." },
  { at: 12, say: 'You need your own account, even just to look. Tap, Create my account.' },
  { at: 17, say: "The next page says Welcome. It's safe. It's run by Auth Zero, who look after our sign-in. There are two ways to do it, so pick one." },
  { at: 24, say: 'Option A is Google. It\'s the quickest, if your invitation came to a Gmail address, and there\'s no new password.' },
  { at: 30.2, say: 'Option B is email and password. Use the address your invitation was sent to, and make up a password.' },
  { at: 37.5, say: 'Then look for our email, and tap the link to verify your address.' },
  { at: 41.3, say: 'Now go back to your invitation, tap Join again, and sign in.' },
  { at: 44, say: "Last, turn on Face ID, your fingerprint, or your phone's PIN. That's how you open CoParent from now on." },
  { at: 49.2, say: "And you're in! If you get stuck, there's more on our help page.", pause: 1.6 },
];

/** Voices every line and returns the film's stretches, each with where it falls in the video. */
async function narrate(duration) {
  const key = process.env.GOOGLE_CLOUD_TTS_API_KEY;
  if (!key) throw new Error('GOOGLE_CLOUD_TTS_API_KEY is not set');
  const dir = `${root}.context/tmp/join`;
  mkdirSync(dir, { recursive: true });
  const clips = await Promise.all(NARRATION.map(async ({ say }, i) => {
    const response = await fetch('https://texttospeech.googleapis.com/v1/text:synthesize', {
      method: 'POST',
      headers: { 'x-goog-api-key': key, 'content-type': 'application/json' },
      body: JSON.stringify({ input: { text: say }, voice: VOICE, audioConfig: { audioEncoding: 'LINEAR16' } }),
    });
    if (!response.ok) throw new Error(`Google TTS answered ${response.status} for line ${i + 1}`);
    writeFileSync(`${dir}/raw-${i}.wav`, Buffer.from((await response.json()).audioContent, 'base64'));
    // The voice comes with silence at both ends, which would sound like dead air between lines.
    const trim = 'silenceremove=start_periods=1:start_threshold=-50dB:start_silence=0.05';
    execFileSync('ffmpeg', ['-y', '-loglevel', 'error', '-i', `${dir}/raw-${i}.wav`,
      '-af', `${trim},areverse,${trim},areverse`, `${dir}/line-${i}.wav`]);
    const seconds = Number(execFileSync('ffprobe', ['-v', 'error', '-show_entries', 'format=duration',
      '-of', 'csv=p=0', `${dir}/line-${i}.wav`]));
    return { file: `${dir}/line-${i}.wav`, seconds };
  }));
  let start = 0;
  return clips.map(({ file, seconds }, i) => {
    const { at, pause = PAUSE } = NARRATION[i];
    const film = (NARRATION[i + 1]?.at ?? duration) - at;
    const length = Math.max(film, LEAD + seconds + pause);
    const stretch = { file, at, film, start, length };
    console.log(`${start.toFixed(1)}s  voice ${seconds.toFixed(1)}s  film x${(film / length).toFixed(2)}  ${NARRATION[i].say}`);
    start += length;
    return stretch;
  });
}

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
  const stretches = await narrate(await page.evaluate(() => window.DURATION));
  const last = stretches.at(-1);
  const total = last.start + last.length;
  const filmAt = (seconds) => {
    const { at, film, start, length } = stretches.findLast((stretch) => stretch.start <= seconds);
    return at + ((seconds - start) * film) / length;
  };
  const voices = stretches.map(({ start }, i) => `[${i + 1}:a]adelay=${Math.round((start + LEAD) * 1000)}:all=1[a${i}]`);
  const mix = `${voices.join(';')};${stretches.map((_, i) => `[a${i}]`).join('')}amix=inputs=${stretches.length}:normalize=0,`
    + `apad,atrim=0:${total.toFixed(3)},loudnorm=I=-16:TP=-1.5:LRA=11,aresample=48000[voice]`;
  // yuv420p and faststart: what an iPhone needs to play it, and to start before it has it all.
  const ffmpeg = spawn('ffmpeg', ['-y', '-loglevel', 'error', '-f', 'image2pipe', '-framerate', `${FPS}`,
    '-c:v', 'mjpeg', '-i', '-', ...stretches.flatMap(({ file }) => ['-i', file]),
    '-filter_complex', mix, '-map', '0:v', '-map', '[voice]', '-c:a', 'aac', '-b:a', '96k', '-ac', '1',
    '-vf', 'scale=864:1080:flags=lanczos:out_color_matrix=bt709:out_range=tv,format=yuv420p',
    '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709', '-color_range', 'tv',
    '-c:v', 'libx264', '-crf', '23', '-preset', 'slow', '-movflags', '+faststart', `${out}/coparent-join.mp4`],
  { stdio: ['pipe', 'inherit', 'inherit'] });
  const closed = new Promise((resolve, reject) => {
    ffmpeg.on('error', reject);
    ffmpeg.on('close', (code) => (code === 0 ? resolve() : reject(new Error(`ffmpeg exited ${code}`))));
  });
  const frames = Math.round(total * FPS);
  for (let frame = 0; frame < frames; frame += 1) {
    const image = await shot(filmAt(frame / FPS), { type: 'jpeg', quality: 95 });
    if (!ffmpeg.stdin.write(image)) await Promise.race([once(ffmpeg.stdin, 'drain'), closed]);
  }
  ffmpeg.stdin.end();
  await closed;
  await shot(3, { path: `${out}/coparent-join-poster.jpg`, type: 'jpeg', quality: 82 });
  await page.evaluate(() => { document.getElementById('play').style.display = 'flex'; });
  await shot(3, { path: `${out}/coparent-join-email.jpg`, type: 'jpeg', quality: 82, clip: { x: 0, y: 0, width: 1080, height: 1110 } });
}
await browser.close();
