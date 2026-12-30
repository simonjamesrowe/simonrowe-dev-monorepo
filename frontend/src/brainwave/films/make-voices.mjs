// Records films/voice/<key>.mp3 from scripts.json and writes when each scene starts to cues.json.
// Needs ffmpeg and GOOGLE_CLOUD_TTS_API_KEY. From the repository root, with the key in the environment:
//   node frontend/src/brainwave/films/make-voices.mjs            only films whose words have changed
//   node frontend/src/brainwave/films/make-voices.mjs y3-clock   that one, whatever has changed
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const here = import.meta.dirname;
const key = process.env.GOOGLE_CLOUD_TTS_API_KEY;
if (!key) throw new Error('GOOGLE_CLOUD_TTS_API_KEY is not set');

// The site's own narration voice (GOOGLE_CLOUD_TTS_VOICE_NAME's default in application.yml).
const VOICE = { languageCode: 'en-AU', name: 'en-AU-Chirp3-HD-Achird' };
const LEAD = 0.3;
const PAUSE = 0.7;
const END = 1.5;
const only = process.argv.slice(2);
const cuesFile = join(here, 'cues.json');
const cues = existsSync(cuesFile) ? JSON.parse(readFileSync(cuesFile, 'utf8')) : {};
const scripts = JSON.parse(readFileSync(join(here, 'scripts.json'), 'utf8'));
const ffmpeg = (...args) => execFileSync('ffmpeg', ['-y', '-loglevel', 'error', ...args]);

async function record({ key: name, scenes }, words) {
  const dir = mkdtempSync(join(tmpdir(), 'film-'));
  try {
    const files = await Promise.all(scenes.map(async (say, i) => {
      const response = await fetch('https://texttospeech.googleapis.com/v1/text:synthesize', {
        method: 'POST',
        headers: { 'x-goog-api-key': key, 'content-type': 'application/json' },
        // Slightly slower than the site's articles: these are listened to while looking.
        body: JSON.stringify({ input: { text: say.replaceAll('’', "'") }, voice: VOICE,
          audioConfig: { audioEncoding: 'LINEAR16', speakingRate: 0.95 } }),
      });
      if (!response.ok) throw new Error(`Google TTS answered ${response.status} for ${name}, scene ${i + 1}`);
      const raw = join(dir, `raw-${i}.wav`);
      writeFileSync(raw, Buffer.from((await response.json()).audioContent, 'base64'));
      const trim = 'silenceremove=start_periods=1:start_threshold=-50dB:start_silence=0.05';
      const file = join(dir, `${i}.wav`);
      ffmpeg('-i', raw, '-af', `${trim},areverse,${trim},areverse,adelay=${i ? 0 : LEAD * 1000},`
        + `apad=pad_dur=${i === scenes.length - 1 ? END : PAUSE}`, '-ar', '24000', '-ac', '1', file);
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

for (const script of scripts) {
  const words = createHash('sha256').update(JSON.stringify([VOICE, script.scenes])).digest('hex').slice(0, 16);
  if (only.length ? only.includes(script.key) : cues[script.key]?.words !== words) await record(script, words);
}
for (const name of Object.keys(cues)) {
  if (!scripts.some((script) => script.key === name)) delete cues[name];
}
writeFileSync(cuesFile, `${JSON.stringify(cues, null, 2)}\n`);
