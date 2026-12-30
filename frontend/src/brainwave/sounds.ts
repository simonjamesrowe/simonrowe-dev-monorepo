/**
 * The little tunes for an answer, made by the browser rather than played from files. They are kept
 * apart from the spoken words (player.ts), which are not turned off with them.
 */
export type Moment = 'first' | 'second' | 'special' | 'again' | 'missed' | 'finish'

/** Seconds from the start, semitones from middle C, seconds to die away, and how loud from 0 to 1. */
export interface Note { at: number; pitch: number; lasts: number; loud: number; soft?: boolean }

const bells = (gap: number, pitches: number[], lasts = 0.7): Note[] =>
  pitches.map((pitch, index) => ({ at: index * gap, pitch, lasts: index === pitches.length - 1 ? lasts * 1.5 : lasts, loud: 0.8 }))
/** Low and round, and swelling rather than struck, so it never sounds like a buzzer. */
const hum = (at: number, pitch: number, lasts: number): Note => ({ at, pitch, lasts, loud: 0.7, soft: true })

const TUNES: Record<Moment, Note[]> = {
  first: bells(0.09, [12, 16, 19, 24]),
  second: bells(0.11, [12, 19]),
  special: [...bells(0.09, [12, 16, 19, 24, 28, 31], 0.9), { at: 0.62, pitch: 36, lasts: 1.6, loud: 0.4 }],
  // Goes up at the end, the way a question does.
  again: [hum(0, 4, 0.5), hum(0.2, 7, 0.8)],
  missed: [hum(0, 7, 0.6), hum(0.26, 4, 0.7), hum(0.52, 0, 1.2)],
  finish: [...bells(0.13, [12, 19, 16, 24]), ...[12, 16, 19, 24].map((pitch) => ({ at: 0.62, pitch, lasts: 1.8, loud: 0.45 }))],
}
const STEPS = [0, 2, 4, 5, 7]

/** Each question's right answer starts a note higher than the last, so a round climbs. */
export function tune(moment: Moment, question = 0): Note[] {
  if (moment !== 'first' && moment !== 'second') return TUNES[moment]
  return TUNES[moment].map((note) => ({ ...note, pitch: note.pitch + STEPS[question % STEPS.length] }))
}

const QUIET = 'brainwave.quiet'
export const soundsOn = () => localStorage.getItem(QUIET) === null
export function setSoundsOn(on: boolean) {
  if (on) localStorage.removeItem(QUIET)
  else {
    localStorage.setItem(QUIET, 'yes')
    hush()
  }
}

let context: AudioContext | null = null
let playing: GainNode | null = null

/** Fades out whatever is still ringing, so it is never heard over a spoken word. */
export function hush() {
  if (context) playing?.gain.setTargetAtTime(0, context.currentTime, 0.03)
  playing = null
}

export function chime(moment: Moment, question = 0) {
  // Not in every browser, nor in the tests. The words on the screen say the same thing.
  if (!soundsOn() || typeof AudioContext === 'undefined') return
  hush()
  context ??= new AudioContext()
  if (context.state === 'suspended') void context.resume().catch(() => undefined)
  playing = perform(context, tune(moment, question))
}

/** Separate so the same notes can be drawn out to a file and measured. */
export function perform(to: BaseAudioContext, notes: Note[]) {
  const out = to.createGain()
  out.gain.value = 0.2
  out.connect(to.destination)
  const start = to.currentTime + 0.02
  for (const { at, pitch, lasts, loud, soft } of notes) {
    const pitchHz = 261.63 * 2 ** (pitch / 12)
    // A bell is its note and a fainter, shorter one two octaves up. A hum has only a trace of the next octave.
    for (const [times, share, length] of soft ? [[1, 1, 1], [2, 0.12, 0.8]] : [[1, 1, 1], [4, 0.22, 0.35]]) {
      const tone = to.createOscillator()
      const level = to.createGain()
      const from = start + at
      const end = from + lasts * length
      tone.frequency.value = pitchHz * times
      level.gain.setValueAtTime(0.0001, from)
      level.gain.exponentialRampToValueAtTime(loud * share, from + (soft ? 0.07 : 0.008))
      level.gain.exponentialRampToValueAtTime(0.0001, end)
      tone.connect(level).connect(out)
      tone.start(from)
      tone.stop(end)
    }
  }
  return out
}

/** The tune for a marked answer. Asking to be shown is not a mistake, so it is met with silence. */
export function chimeFor({ right, again, special = false, gaveUp = false }: {
  right: boolean | null; again: boolean; special?: boolean; gaveUp?: boolean
}, { go, position }: { go: number; position: number }) {
  if (right) chime(special ? 'special' : go === 1 ? 'first' : 'second', position)
  else if (!gaveUp) chime(again ? 'again' : 'missed')
}
