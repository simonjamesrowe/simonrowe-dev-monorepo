// Records films/voice/<key>.mp3 from scripts.json and the two lesson files, and writes when each scene starts to cues.json.
// Needs ffmpeg and GOOGLE_CLOUD_TTS_API_KEY. From the repository root, with the key in the environment:
//   node frontend/src/brainwave/films/make-voices.mjs            only films whose words have changed
//   node frontend/src/brainwave/films/make-voices.mjs y3-clock   that one, whatever has changed
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import { QUIET, readLessons } from './lessonText.ts';

const here = import.meta.dirname;
const key = process.env.GOOGLE_CLOUD_TTS_API_KEY;
if (!key) throw new Error('GOOGLE_CLOUD_TTS_API_KEY is not set');

// The site's own narration voice (GOOGLE_CLOUD_TTS_VOICE_NAME's default in application.yml).
const VOICE = { languageCode: 'en-AU', name: 'en-AU-Chirp3-HD-Achird' };
const only = process.argv.slice(2);
const cuesFile = join(here, 'cues.json');
const cues = existsSync(cuesFile) ? JSON.parse(readFileSync(cuesFile, 'utf8')) : {};
const read = (file) => readFileSync(join(here, file), 'utf8');
const scripts = [...JSON.parse(read('scripts.json')), ...['lessons-3-4.txt', 'lessons-5-6.txt'].flatMap((file) => readLessons(read(file)))];
const ffmpeg = (...args) => execFileSync('ffmpeg', ['-y', '-loglevel', 'error', ...args]);

const TRIES = 6;
/** Asks again after a wait when Google says there have been too many requests this minute. */
async function speak(text, where) {
  for (let go = 1; ; go++) {
    const response = await fetch('https://texttospeech.googleapis.com/v1/text:synthesize', {
      method: 'POST',
      headers: { 'x-goog-api-key': key, 'content-type': 'application/json' },
      // Slightly slower than the site's articles: these are listened to while looking.
      body: JSON.stringify({ input: { text }, voice: VOICE, audioConfig: { audioEncoding: 'LINEAR16', speakingRate: 0.95 } }),
    });
    if (response.ok) return Buffer.from((await response.json()).audioContent, 'base64');
    if (response.status !== 429 || go === TRIES) throw new Error(`Google TTS answered ${response.status} for ${where}`);
    await new Promise((resolve) => setTimeout(resolve, 15_000));
  }
}

async function record({ key: name, scenes }, words) {
  const dir = mkdtempSync(join(tmpdir(), 'film-'));
  try {
    const files = await Promise.all(scenes.map(async (say, i) => {
      const raw = join(dir, `raw-${i}.wav`);
      const text = say.replaceAll('’', "'").replaceAll(/[“”]/g, '"');
      writeFileSync(raw, await speak(text, `${name}, scene ${i + 1}`));
      const trim = 'silenceremove=start_periods=1:start_threshold=-50dB:start_silence=0.05';
      const file = join(dir, `${i}.wav`);
      ffmpeg('-i', raw, '-af', `${trim},areverse,${trim},areverse,adelay=${i ? 0 : QUIET.lead * 1000},`
        + `apad=pad_dur=${i === scenes.length - 1 ? QUIET.end : QUIET.pause}`, '-ar', '24000', '-ac', '1', file);
      return file;
    }));
    const lengths = files.map((file) => Number(execFileSync('ffprobe', ['-v', 'error',
      '-show_entries', 'format=duration', '-of', 'csv=p=0', file])));
    const list = join(dir, 'list.txt');
    writeFileSync(list, files.map((file) => `file '${file}'`).join('\n'));
    ffmpeg('-f', 'concat', '-safe', '0', '-i', list, '-b:a', '40k', join(here, 'voice', `${name}.mp3`));
    let at = 0;
    const starts = lengths.map((length) => {
      const start = at;
      at += length;
      return Math.round(start * 100) / 100;
    });
    cues[name] = { words, starts, length: Math.round(at * 100) / 100 };
    console.log(`${name}  ${at.toFixed(1)}s`);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

const save = () => writeFileSync(cuesFile, `${JSON.stringify(
  Object.fromEntries(scripts.filter(({ key: name }) => cues[name]).map(({ key: name }) => [name, cues[name]])), null, 2)}\n`);
const waiting = scripts.map((script) => ({
  script, words: createHash('sha256').update(JSON.stringify([VOICE, script.scenes])).digest('hex').slice(0, 16),
})).filter(({ script, words }) => only.length ? only.includes(script.key) : cues[script.key]?.words !== words);
// A few at a time. Each is kept as it is made, so one that fails does not lose the others.
await Promise.all(Array.from({ length: 3 }, async () => {
  for (let next = waiting.shift(); next; next = waiting.shift()) {
    await record(next.script, next.words);
    save();
  }
}));
save();
