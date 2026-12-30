import cues from './cues.json'
import scripts from './scripts.json'

/**
 * Short films for what is easier seen than read. The words are in scripts.json, which is also
 * what is read out, and make-voices.mjs records them and writes down when each scene starts.
 */
export interface Film {
  /** The skill it is about. */
  key: string
  title: string
  /** What is said, scene by scene. */
  scenes: string[]
  /** When each scene starts, in seconds. */
  starts: number[]
  length: number
}

export const FILMS: Film[] = scripts.map((script) => {
  const { starts, length } = (cues as Record<string, { starts: number[]; length: number }>)[script.key]
  return { ...script, starts, length }
})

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
