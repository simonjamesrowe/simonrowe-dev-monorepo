/**
 * Reads the grammar films, which are written out in lessons-3-4.txt and lessons-5-6.txt.
 *
 *   == g3-verbs | What is a verb?
 *   ! What it is, in a sentence.
 *   ? How to find one.
 *   * An example, with the [v:words] it is about marked.
 *
 *   What is said in one scene. The number marks {1}when something happens.
 *   - {1}The frog [v:jumps|verb]{2} into the pond.
 *
 *   & A scene that starts with an ampersand carries on with the same board.
 *
 * A board has a line for each thing on it: - is a sentence, # a big one, ~ a small one, ✓ and ✗ a right
 * and a wrong one, and :: a row of pictures, such as `:: 🐸>jump jump{1} | 🐭>on>📦 on{2}`. A line appears
 * at the number it starts with, or else with its scene. A picture with words appears at its own
 * number. Without words it is there all along, and moves at its number.
 * In square brackets, before the colon:
 *
 *   v n a d  lights up. Verbs, nouns, adjectives and adverbs keep the same colour in every film
 *   x        is crossed out
 *   +        is put in
 *   ~        is taken away
 *   _        is a gap until then
 *
 * No imports, because make-voices.mjs reads this too.
 */
export type Kind = '' | 'v' | 'n' | 'a' | 'd' | 'x' | '+' | '~' | '_'
/** A moment: how far through what is said in a scene. */
export interface Mark { scene: number; part: number }
export interface Piece { kind: Kind; text: string; label?: string; at: Mark }
export interface Picture { emoji: string; act: string; by?: string; text: string; at: Mark }
export interface Row { look: '-' | '#' | '~' | '✓' | '✗' | '::'; at: Mark; pieces: Piece[]; pictures: Picture[] }
/** Everything on screen together, from its first scene until the next board. */
export interface Board { from: number; rows: Row[] }
export interface LessonScript {
  key: string
  title: string
  rule: string
  trick: string
  examples: Piece[][]
  scenes: string[]
  boards: Board[]
}

/** The quiet put round each scene when it is recorded, in seconds. */
export const QUIET = { lead: 0.3, pause: 0.7, end: 1.5 }

const NUMBER = /\{(\d)\}/g
const PIECE = /\[(?:([vnadx+~_]):)?([^\]|]+)(?:\|([^\]]+))?\](?:\{(\d)\})?/g
const PICTURE = /^([^\s>]+)(?:>([a-z]+))?(?:>(\S+))?\s*([^{]*?)(?:\{(\d)\})?$/u

/** How long something takes to say, near enough: a letter is one, and a stop is as long as several. */
const spoken = (text: string) => text.length + 9 * (text.match(/[.?!](?=\s|$)/g)?.length ?? 0) + 4 * (text.match(/,(?=\s|$)/g)?.length ?? 0)

export function readLessons(text: string): LessonScript[] {
  return text.trim().split(/^== /m).filter(Boolean).map(lesson)
}

function lesson(text: string): LessonScript {
  const [head, ...blocks] = text.trim().split(/\n\n+/)
  const [first, ...about] = head.split('\n')
  const [key, title] = first.split(' | ')
  const wrong = (what: string) => new Error(`${key}: ${what}`)
  const only = (mark: string) => {
    const found = about.filter((line) => line.startsWith(mark))
    if (found.length !== 1) throw wrong(`needs one line starting ${mark}`)
    return found[0].slice(2)
  }
  const scenes: string[] = []
  const boards: Board[] = []
  // A board can use the numbers of any of its scenes, so they are all read before its lines are.
  const lines: { board: number; scene: number; line: string }[] = []
  const marks: Record<string, Mark>[] = []
  blocks.forEach((block, scene) => {
    const [said, ...board] = block.split('\n')
    const on = said.startsWith('& ')
    if (!on) {
      boards.push({ from: scene, rows: [] })
      marks.push({})
    }
    const say = on ? said.slice(2) : said
    const plain = say.replace(NUMBER, '')
    scenes.push(plain)
    for (const found of say.matchAll(NUMBER)) {
      const held = marks[marks.length - 1]
      if (held[found[1]]) throw wrong(`has the number ${found[1]} twice in “${plain}”`)
      held[found[1]] = { scene, part: spoken(say.slice(0, found.index).replace(NUMBER, '')) / spoken(plain) }
    }
    board.forEach((line) => lines.push({ board: boards.length - 1, scene, line }))
  })
  for (const { board, scene, line } of lines) {
    const at = (number: string | undefined, otherwise: Mark): Mark => {
      if (number === undefined) return otherwise
      const mark = marks[board][number]
      if (!mark) throw wrong(`never says {${number}}, for “${line}”`)
      return mark
    }
    const [, look, number, rest] = /^(-|#|~|✓|✗|::) (?:\{(\d)\})?(.+)$/u.exec(line) ?? []
    if (!rest) throw wrong(`has a line that means nothing: ${line}`)
    const shown = at(number, { scene, part: 0 })
    boards[board].rows.push({
      look: look as Row['look'], at: shown,
      pieces: look === '::' ? [] : pieces(rest, (each) => at(each, shown)),
      pictures: look !== '::' ? [] : rest.split(' | ').map((one) => {
        const [, emoji, act = '', by, words, each] = PICTURE.exec(one.trim()) ?? []
        if (!emoji) throw wrong(`has a picture that means nothing: ${one}`)
        return { emoji, act, by, text: words, at: at(each, shown) }
      }),
    })
  }
  const examples = about.filter((line) => line.startsWith('* ')).map((line) => pieces(line.slice(2), () => ({ scene: 0, part: 0 })))
  return { key, title, rule: only('! '), trick: only('? '), examples, scenes, boards }
}

function pieces(line: string, at: (number: string | undefined) => Mark): Piece[] {
  const found: Piece[] = []
  let end = 0
  for (const match of line.matchAll(PIECE)) {
    if (match.index > end) found.push({ kind: '', text: line.slice(end, match.index), at: at(undefined) })
    found.push({ kind: (match[1] ?? 'v') as Kind, text: match[2], label: match[3], at: at(match[4]) })
    end = match.index + match[0].length
  }
  if (end < line.length) found.push({ kind: '', text: line.slice(end), at: at(undefined) })
  return found
}
