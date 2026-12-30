/** A run of letters, and what to say about it. */
export interface Piece { text: string; kind: 'same' | 'wrong' | 'missed' }

/** Splits a word around its tricky letters, so they can be underlined. */
export function trickyParts(word: string, tricky: string | null): [string, string, string] {
  const at = tricky ? word.toLowerCase().indexOf(tricky.toLowerCase()) : -1
  return at < 0 || !tricky ? [word, '', '']
    : [word.slice(0, at), word.slice(at, at + tricky.length), word.slice(at + tricky.length)]
}

/**
 * Lines up what was typed with the word, letter by letter. Letters that should not be there are
 * marked in `typed`; letters that were left out are marked in `word`.
 */
export function compare(typed: string, word: string): { typed: Piece[]; word: Piece[] } {
  const a = [...typed.toLowerCase()]
  const b = [...word]
  const same = (i: number, j: number) => a[i] === b[j].toLowerCase()
  const longest = Array.from({ length: a.length + 1 }, () => new Array<number>(b.length + 1).fill(0))
  for (let i = a.length - 1; i >= 0; i--) {
    for (let j = b.length - 1; j >= 0; j--) {
      longest[i][j] = same(i, j) ? longest[i + 1][j + 1] + 1 : Math.max(longest[i + 1][j], longest[i][j + 1])
    }
  }
  const left: Piece[] = []
  const right: Piece[] = []
  const add = (pieces: Piece[], text: string, kind: Piece['kind']) => {
    const last = pieces[pieces.length - 1]
    if (last?.kind === kind) last.text += text
    else pieces.push({ text, kind })
  }
  let i = 0
  let j = 0
  while (i < a.length || j < b.length) {
    if (i < a.length && j < b.length && same(i, j)) {
      add(left, a[i++], 'same')
      add(right, b[j++], 'same')
    } else if (j >= b.length || (i < a.length && longest[i + 1][j] >= longest[i][j + 1])) {
      add(left, a[i++], 'wrong')
    } else {
      add(right, b[j++], 'missed')
    }
  }
  return { typed: left, word: right }
}

const MAX_TYPED = 40

/** What is in the box after a key, for keys that write. Null for a key that does not. */
export function typeKey(value: string, key: string, spaced: boolean): string | null {
  if (key === 'Backspace') return value.slice(0, -1)
  const letter = key === '’' ? "'" : key.toLowerCase()
  if (!/^[a-z'-]$/.test(letter) && !(spaced && letter === ' ' && value !== '' && !value.endsWith(' '))) return null
  return value.length < MAX_TYPED ? value + letter : value
}
