// Renders index.html to frontend/public/videos/game-helpers.mp4, with its picture (the poster and
// the one in the helpers' email) and its captions (frontend/src/brainwave/game-helpers.vtt).
// Needs ffmpeg, the frontend's dev dependencies (Playwright) and GOOGLE_CLOUD_TTS_API_KEY for the
// voice. From the repository root, with the key in the environment:
//   node docs/videos/game-helpers/render.mjs            all of it
//   node docs/videos/game-helpers/render.mjs 5 20 41    only those seconds, as stills in .context/tmp
// shots/ holds screenshots of the grown-ups' pages, 1280 wide at 1.5 times, taken on a local copy
// with an invented family. shots.js has where each button is. Retake one when its page changes.
import { execFileSync, spawn } from 'node:child_process';
import { once } from 'node:events';
import { mkdirSync, writeFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = fileURLToPath(new URL('../../../', import.meta.url));
const { chromium } = createRequire(`${root}frontend/package.json`)('@playwright/test');
const FPS = 30;
const PARTS = 4;
const stills = process.argv.slice(2).map(Number);
const work = `${root}.context/tmp/game-helpers`;
mkdirSync(work, { recursive: true });

// The site's own narration voice (GOOGLE_CLOUD_TTS_VOICE_NAME's default in application.yml).
const VOICE = { languageCode: 'en-AU', name: 'en-AU-Chirp3-HD-Achird' };
const LEAD = 0.15;
const PAUSE = 0.4;
// `at` is the second of index.html's film where the line starts. A line longer than its stretch
// of film slows that stretch down to fit, so the picture never runs ahead of the voice.
const NARRATION = [
  { at: 0, say: "You've been asked to help with Not Learning is Concerning, the children's learning game. Here's what you can see and do." },
  { at: 6.2, say: "There's nothing to accept. Press Sign in, and use the same account as for CoParent. That's Google, or your email and password. Face ID doesn't work here." },
  { at: 14.4, say: "First you'll see Progress. Choose a child at the top, to see what they know, when they've played, and what they get wrong." },
  { at: 24, say: 'To tell them well done, press Write a message. Pick one or write your own, sign it with the name they call you, and press Send.' },
  { at: 33.5, say: "It pops up on their screen. Straight away if they're playing, or when they next sign in." },
  { at: 40, say: "To try the game yourself, press See what Pip sees. It's a copy, so nothing you do there counts." },
  { at: 47, say: 'When new spellings come home, go to Scan words, and take a photo of the spelling book. The words go straight into the game.' },
  { at: 56, say: 'Curriculum shows everything for their years, with short films to watch. You can choose what they practise next.' },
  { at: 63, say: 'In Settings, you can change their school year, and when they stop playing. And if they forget their secret pictures, let them choose new ones.' },
  { at: 72.5, say: "You can set up a laptop there too. It signs you out, so the children can't open these pages." },
  { at: 77, say: "Last, tell us what you think. Press Help, and say what works, and what doesn't." },
  { at: 81, say: 'Thank you!', pause: 2 },
];

/** Voices every line and returns the film's stretches, each with where it falls in the video. */
async function narrate(duration) {
  const key = process.env.GOOGLE_CLOUD_TTS_API_KEY;
  if (!key) throw new Error('GOOGLE_CLOUD_TTS_API_KEY is not set');
  const clips = await Promise.all(NARRATION.map(async ({ say }, i) => {
    const response = await fetch('https://texttospeech.googleapis.com/v1/text:synthesize', {
      method: 'POST',
      headers: { 'x-goog-api-key': key, 'content-type': 'application/json' },
      body: JSON.stringify({ input: { text: say }, voice: VOICE, audioConfig: { audioEncoding: 'LINEAR16' } }),
    });
    if (!response.ok) throw new Error(`Google TTS answered ${response.status} for line ${i + 1}`);
    writeFileSync(`${work}/raw-${i}.wav`, Buffer.from((await response.json()).audioContent, 'base64'));
    // The voice comes with silence at both ends, which would sound like dead air between lines.
    const trim = 'silenceremove=start_periods=1:start_threshold=-50dB:start_silence=0.05';
    execFileSync('ffmpeg', ['-y', '-loglevel', 'error', '-i', `${work}/raw-${i}.wav`,
      '-af', `${trim},areverse,${trim},areverse`, `${work}/line-${i}.wav`]);
    const seconds = Number(execFileSync('ffprobe', ['-v', 'error', '-show_entries', 'format=duration',
      '-of', 'csv=p=0', `${work}/line-${i}.wav`]));
    return { file: `${work}/line-${i}.wav`, seconds };
  }));
  let start = 0;
  return clips.map(({ file, seconds }, i) => {
    const { at, say, pause = PAUSE } = NARRATION[i];
    const film = (NARRATION[i + 1]?.at ?? duration) - at;
    const length = Math.max(film, LEAD + seconds + pause);
    const stretch = { file, at, film, start, length, seconds, say };
    console.log(`${start.toFixed(1)}s  voice ${seconds.toFixed(1)}s  film x${(film / length).toFixed(2)}  ${say}`);
    start += length;
    return stretch;
  });
}

/** One caption a sentence, sharing out each line's time by length. */
function captions(stretches) {
  const time = (seconds) => new Date(seconds * 1000).toISOString().slice(11, 23);
  const cues = stretches.flatMap(({ start, seconds, say }) => {
    let from = start + LEAD;
    return say.match(/[^.!?]+[.!?]+/g).map((sentence) => {
      const to = from + (seconds * sentence.length) / say.length;
      const cue = `${time(from)} --> ${time(to)}\n${sentence.trim().replaceAll("'", '’')}`;
      from = to;
      return cue;
    });
  });
  writeFileSync(`${root}frontend/src/brainwave/game-helpers.vtt`, `WEBVTT\n\n${cues.join('\n\n')}\n`);
}

const browser = await chromium.launch();
async function open() {
  const page = await browser.newPage({ viewport: { width: 1280, height: 720 }, deviceScaleFactor: 1.5 });
  await page.goto(pathToFileURL(fileURLToPath(new URL('index.html', import.meta.url))).href);
  await page.evaluate(() => window.ready);
  return async (seconds, options) => {
    await page.evaluate((ms) => window.seek(ms), seconds * 1000);
    return page.screenshot(options);
  };
}

/** Draws some of the frames into a silent piece of the film. */
async function film(part, from, to, filmAt) {
  const shot = await open();
  // yuv420p: what an iPhone needs to play it.
  const ffmpeg = spawn('ffmpeg', ['-y', '-loglevel', 'error', '-f', 'image2pipe', '-framerate', `${FPS}`, '-c:v', 'mjpeg', '-i', '-',
    '-vf', 'scale=1920:1080:out_color_matrix=bt709:out_range=tv,format=yuv420p',
    '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709', '-color_range', 'tv',
    '-c:v', 'libx264', '-crf', '25', '-preset', 'medium', '-threads', '2', part], { stdio: ['pipe', 'inherit', 'inherit'] });
  const closed = new Promise((resolve, reject) => {
    ffmpeg.on('error', reject);
    ffmpeg.on('close', (code) => (code === 0 ? resolve() : reject(new Error(`ffmpeg exited ${code}`))));
  });
  for (let frame = from; frame < to; frame += 1) {
    const image = await shot(filmAt(frame / FPS), { type: 'jpeg', quality: 93 });
    if (!ffmpeg.stdin.write(image)) await Promise.race([once(ffmpeg.stdin, 'drain'), closed]);
  }
  ffmpeg.stdin.end();
  await closed;
}

if (stills.length > 0) {
  const shot = await open();
  for (const second of stills) await shot(second, { path: `${work}/${second}.png` });
} else {
  const out = `${root}frontend/public/videos`;
  const page = await browser.newPage();
  await page.goto(pathToFileURL(fileURLToPath(new URL('index.html', import.meta.url))).href);
  const stretches = await narrate(await page.evaluate(() => window.DURATION));
  captions(stretches);
  const last = stretches.at(-1);
  const total = last.start + last.length;
  const filmAt = (seconds) => {
    const { at, film: length, start, length: takes } = stretches.findLast((stretch) => stretch.start <= seconds);
    return at + ((seconds - start) * length) / takes;
  };
  const frames = Math.round(total * FPS);
  const parts = Array.from({ length: PARTS }, (_, i) => `${work}/part-${i}.mp4`);
  await Promise.all(parts.map((part, i) => film(part, Math.round((frames * i) / PARTS), Math.round((frames * (i + 1)) / PARTS), filmAt)));
  writeFileSync(`${work}/parts.txt`, parts.map((part) => `file '${part}'`).join('\n'));
  const voices = stretches.map(({ start }, i) => `[${i + 1}:a]adelay=${Math.round((start + LEAD) * 1000)}:all=1[a${i}]`);
  const mix = `${voices.join(';')};${stretches.map((_, i) => `[a${i}]`).join('')}amix=inputs=${stretches.length}:normalize=0,`
    + `apad,atrim=0:${total.toFixed(3)},loudnorm=I=-16:TP=-1.5:LRA=11,aresample=48000[voice]`;
  execFileSync('ffmpeg', ['-y', '-loglevel', 'error', '-f', 'concat', '-safe', '0', '-i', `${work}/parts.txt`,
    ...stretches.flatMap(({ file }) => ['-i', file]), '-filter_complex', mix, '-map', '0:v', '-map', '[voice]',
    '-c:v', 'copy', '-c:a', 'aac', '-b:a', '96k', '-ac', '1', '-movflags', '+faststart', `${out}/game-helpers.mp4`]);
  const shot = await open();
  await shot(3, { path: `${work}/first.png` });
  const cover = await browser.newPage({ viewport: { width: 1280, height: 720 } });
  await cover.goto(pathToFileURL(fileURLToPath(new URL('index.html', import.meta.url))).href);
  await cover.evaluate(() => window.ready.then(() => { window.seek(3000); document.getElementById('play').style.display = 'flex'; }));
  await cover.screenshot({ path: `${out}/game-helpers.jpg`, type: 'jpeg', quality: 84 });
}
await browser.close();
