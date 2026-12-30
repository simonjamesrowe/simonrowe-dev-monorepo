import { describe, expect, it } from 'vitest'

import { compare, trickyParts, typeKey } from './spelling'
import { tutorNote } from './text'

const kinds = (pieces: { text: string; kind: string }[], kind: string) =>
  pieces.filter((piece) => piece.kind === kind).map((piece) => piece.text)

describe('comparing what was typed with the word', () => {
  it('marks letters left out in the word, and extra ones in what was typed', () => {
    const left = compare('dissapear', 'disappear')
    expect(kinds(left.typed, 'wrong')).toEqual(['s'])
    expect(kinds(left.word, 'missed')).toEqual(['p'])
  })

  it.each([['yatch', 'yacht'], ['', 'rhythm'], ['zzz', 'conscience'], ['Accomodate', 'accommodate']])(
    'loses no letters from either: %s, %s', (typed, word) => {
      const lined = compare(typed, word)
      expect(lined.typed.map((piece) => piece.text).join('')).toBe(typed.toLowerCase())
      expect(lined.word.map((piece) => piece.text).join('')).toBe(word)
    })

  it('finds nothing wrong with the right word', () => {
    expect(compare('necessary', 'necessary').word).toEqual([{ text: 'necessary', kind: 'same' }])
  })
})

describe('typing', () => {
  it('writes letters, apostrophes and hyphens, and ignores every other key', () => {
    expect(typeKey('do', 'N', false)).toBe('don')
    expect(typeKey('don', '’', false)).toBe("don'")
    expect(typeKey('co', '-', false)).toBe('co-')
    for (const key of ['Shift', 'Tab', '1', 'é', 'Enter']) expect(typeKey('do', key, false)).toBeNull()
    expect(typeKey('dog', 'Backspace', false)).toBe('do')
  })

  it('only takes a space when the answer has one, and never two together', () => {
    expect(typeKey('ice', ' ', false)).toBeNull()
    expect(typeKey('ice', ' ', true)).toBe('ice ')
    expect(typeKey('ice ', ' ', true)).toBeNull()
    expect(typeKey('', ' ', true)).toBeNull()
  })
})

it('underlines the tricky letters, or nothing when there are none', () => {
  expect(trickyParts('disappear', 'pp')).toEqual(['disa', 'pp', 'ear'])
  expect(trickyParts('disappear', null)).toEqual(['disappear', '', ''])
})

it('writes the tutor only what is still going wrong, words once each', () => {
  const child = { nickname: 'Pip', year: 3 } as Parameters<typeof tutorNote>[0]
  const mistake = { day: '2026-12-29', rightSince: false }
  const note = tutorNote(child, {
    need: 1, got: 0, shiny: 0, days: [{ day: '2026-12-29', answers: 8, right: 6, points: 60 }],
    mistakes: [
      { ...mistake, word: 'disappear', typed: 'dissapear' }, { ...mistake, word: 'disappear', typed: 'disapear' },
      { ...mistake, word: 'strength', typed: 'strenth', rightSince: true },
    ],
    maths: {
      skills: { strands: [], got: 0, total: 29, testSize: 8 },
      mistakes: [
        { ...mistake, skill: 'Adding fractions', question: '{1/5} + {2/5} = ?', typed: '3/10', answer: '{3/5}' },
        { ...mistake, skill: 'Clocks', question: 'What time is it?', typed: null, answer: 'ten past two' },
        { ...mistake, skill: 'Money', question: 'How much change?', typed: '20', answer: '25', rightSince: true },
      ],
    },
    grammar: {
      skills: { strands: [], got: 0, total: 22, testSize: 22 },
      mistakes: [{ ...mistake, skill: 'Verbs', question: 'Click on the verb. The dog barked.', typed: 'dog', answer: 'barked' }],
    },
    papers: [],
    reading: {
      read: 1, finished: 0, weeksLeft: 2, skills: [],
      mistakes: [
        { ...mistake, story: 'The Kite', skill: 'Prove it', question: 'Which sentence shows it?', typed: null, answer: 'Up it went.' },
        { ...mistake, story: 'The Gate', skill: 'Find it', question: 'Who came?', typed: 'the cat', answer: 'the dog', rightSince: true },
      ],
    },
  })
  expect(note).toContain('Practised on 1 day. 6 of 8 answers right first time.')
  expect(note.match(/disappear/g)).toHaveLength(1)
  expect(note).not.toContain('strength')
  expect(note).toContain('- Adding fractions: 1/5 + 2/5 = ? (put 3/10, answer 3/5)')
  expect(note).toContain('- Clocks: What time is it? (asked to be shown, answer ten past two)')
  expect(note).toContain('- Verbs: Click on the verb. The dog barked. (put dog, answer barked)')
  expect(note).not.toContain('Money')
  expect(note).toContain('- The Kite, prove it: Which sentence shows it? (asked to see it, answer “Up it went.”)')
  expect(note).not.toContain('The Gate')
})
