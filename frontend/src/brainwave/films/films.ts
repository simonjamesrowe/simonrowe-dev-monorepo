import cues from './cues.json'
import LOWER from './lessons-3-4.txt?raw'
import UPPER from './lessons-5-6.txt?raw'
import { QUIET, readLessons, type LessonScript, type Mark } from './lessonText'
import scripts from './scripts.json'
import type { Course } from '../types'

/**
 * Short films: one for every grammar skill, and for the maths that is easier seen than read. The
 * words are in scripts.json for maths and in the two lesson files for grammar. They are also what is
 * read out, and make-voices.mjs records them and writes down when each scene starts.
 */
export interface Film {
  /** The skill it is about. */
  key: string
  course: Course
  title: string
  /** What is said, scene by scene. */
  scenes: string[]
  /** When each scene starts, in seconds. */
  starts: number[]
  length: number
  /** What is written on the board, and the same thing in short. The maths ones are drawn instead. */
  lesson?: LessonScript
}

const timed = (key: string) => {
  const { starts, length } = (cues as Record<string, { starts: number[]; length: number }>)[key]
  return { starts, length }
}
export const FILMS: Film[] = [
  ...scripts.map((script): Film => ({ ...script, course: 'maths', ...timed(script.key) })),
  ...[LOWER, UPPER].flatMap(readLessons).map((lesson): Film => (
    { key: lesson.key, course: 'grammar', title: lesson.title, scenes: lesson.scenes, ...timed(lesson.key), lesson }
  )),
]

export const filmOf = (skill: string | undefined) => FILMS.find((film) => film.key === skill)

/** Which scene is on at a time in the film. */
export const sceneAt = ({ starts }: Pick<Film, 'starts'>, time: number) => Math.max(0, starts.filter((start) => start <= time).length - 1)

/** How far something has got, from 0 to 1, between two points of a scene given as parts of its length. */
export type On = (scene: number, from?: number, to?: number) => number

export function progress({ starts, length }: Pick<Film, 'starts' | 'length'>, time: number, still: boolean): On {
  return (scene, from = 0, to = from + 0.18) => {
    const start = starts[scene]
    const lasts = (starts[scene + 1] ?? length) - start
    const done = Math.min(1, Math.max(0, (time - start - from * lasts) / ((to - from) * lasts)))
    // Someone who has asked for less movement sees each change happen at once.
    return still ? Number(done > 0) : done * done * (3 - 2 * done)
  }
}

/** When a word is said, in seconds, worked out from how far through its scene it comes. */
export function saidAt({ starts, length }: Pick<Film, 'starts' | 'length'>, { scene, part }: Mark): number {
  const last = scene === starts.length - 1
  const from = starts[scene] + (scene === 0 ? QUIET.lead : 0)
  const to = (last ? length : starts[scene + 1]) - (last ? QUIET.end : QUIET.pause)
  return from + part * (to - from)
}
