import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { App } from '../App'
import { filmOf } from '../films/films'
import type { Home, SkillAnswered, SkillMark, SkillsOverview, SkillQuestion, SkillRound, Picture } from '../types'
import { Drawing } from './Drawing'
import { Layout } from './Written'

const HOME: Home = {
  childId: 'pip', nickname: 'Pip', mascot: 'fox', year: 6, week: 40, today: 40, dailyLimit: 150, best: 0, words: [],
  again: 0, got: 0, shiny: 0, suggestion: 'NEW', testSize: 10, league: [], winners: [], playNext: ['READING', 'SPELLING', 'MATHS'],
  topic: null, closed: false, trying: false,
}
const MATHS: SkillsOverview = {
  got: 1, total: 3, testSize: 11,
  strands: [
    { name: 'Calculating', skills: [
      { key: 'y6-long-division', name: 'Long division', notepad: true, state: 'NEED', started: true },
      { key: 'y6-in-order', name: 'What to do first', notepad: false, state: 'GOT', started: true },
    ] },
    { name: 'Shape', skills: [{ key: 'y6-angles', name: 'Missing angles', notepad: false, state: 'NEED', started: false }] },
  ],
}
const LAYOUT = '       3  7\n    ┌──────\n 14 │  5 18'
const question = (over: Partial<SkillQuestion> = {}): SkillQuestion => ({
  position: 0, go: 1, key: 'y6-in-order', skill: 'What to do first', fresh: false, notepad: false, text: '3 + 4 × 2 = ?', picture: null, ask: 'NUMBER',
  choices: [], before: null, after: null, passage: null, picks: 0, hint: null, ...over,
})
const round = (over: Partial<SkillRound> = {}): SkillRound => ({
  roundId: 'm1', kind: 'PRACTICE', total: 2, notepad: 0, question: question(), marks: [], points: 0, ...over,
})
const second = round({ question: question({ position: 1, text: 'The second one' }) })
const answered = (over: Partial<SkillAnswered> = {}): SkillAnswered => ({
  right: true, note: null, method: { answer: '11', steps: ['4 × 2 = 8', '3 + 8 = 11'], layout: null }, points: 10,
  became: null, again: false, next: second, ...over,
})
const mark = (over: Partial<SkillMark> = {}): SkillMark => ({
  key: 'y6-long-division', skill: 'Long division', text: '518 ÷ 14 = ?', picture: null, before: null, after: null, passage: null, typed: '36',
  right: false, state: 'NEED', method: { answer: '37', steps: ['Check: 37 × 14 = 518'], layout: LAYOUT }, ...over,
})

let replies: Record<string, unknown>
let calls: { route: string; body: unknown }[]

beforeEach(() => {
  localStorage.setItem('brainwave.laptop', 'laptop-token')
  sessionStorage.setItem('brainwave.child', 'child-token')
  calls = []
  replies = { 'GET /home': HOME, 'GET /maths': MATHS, 'GET /grammar': MATHS, 'GET /reading': { next: null, fresh: [], read: [], finished: 0 } }
  vi.stubGlobal('fetch', vi.fn(async (path: string, init: RequestInit = {}) => {
    const route = `${init.method ?? 'GET'} ${path.replace('/api/brainwave/play', '')}`
    calls.push({ route, body: typeof init.body === 'string' ? JSON.parse(init.body) : undefined })
    const reply = replies[route]
    if (reply instanceof Response) return reply.clone()
    if (reply instanceof Error) throw reply
    if (reply === undefined) throw new Error(`Unexpected ${route}`)
    return new Response(JSON.stringify(reply))
  }))
})
afterEach(() => {
  vi.unstubAllGlobals()
  localStorage.clear()
  sessionStorage.clear()
})

const open = (path: string) => render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>)
const sent = (route: string) => calls.filter((call) => call.route === route)
const box = () => screen.getByRole('textbox', { name: /^Your answer/ })
async function play(first: SkillRound = round()) {
  replies['GET /maths/rounds/current'] = first
  open('/maths/round')
  await screen.findByRole('button', { name: 'Check' })
}

describe('choosing maths', () => {
  it('starts a mixture from home, and says when a notepad is needed before the first question', async () => {
    replies['POST /maths/rounds'] = round({ total: 6, notepad: 3 })
    open('/')
    await userEvent.click(await screen.findByRole('button', { name: 'Start maths' }))
    expect(sent('POST /maths/rounds')[0].body).toEqual({ kind: 'PRACTICE' })
    expect(await screen.findByRole('heading', { name: 'Grab your notepad and a pencil' })).toBeInTheDocument()
    expect(screen.getByText(/You’ll need them for 3 of these 6 questions/)).toBeInTheDocument()
    expect(screen.queryByText('3 + 4 × 2 = ?')).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'I’ve got them' }))
    expect(screen.getByRole('heading', { name: '3 + 4 × 2 = ?' })).toBeInTheDocument()
    expect(box()).toHaveFocus()
  })

  it('shows what is known, and starts the skill that was chosen', async () => {
    replies['POST /maths/rounds'] = round()
    open('/maths')
    expect(await screen.findByRole('heading', { name: 'Got 1 skill. 2 to go.' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'What to do first Got it' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Long division needs your notepad Started' }))
    expect(sent('POST /maths/rounds')[0].body).toEqual({ kind: 'PRACTICE', skill: 'y6-long-division' })
  })
})

describe('a round of maths', () => {
  it('takes the keyboard, marks with Enter, adds the points and moves on with Enter', async () => {
    replies['POST /maths/answers'] = answered()
    await play()
    await screen.findByText('40 pts')
    await userEvent.keyboard('11{Enter}')
    expect(await screen.findByRole('heading', { name: 'Got it first go! 10 points.' })).toBeInTheDocument()
    expect(screen.getByText('50 pts')).toBeInTheDocument()
    expect(sent('POST /maths/answers')[0].body).toEqual({ roundId: 'm1', position: 0, go: 1, typed: '11', showMe: false })
    // Holding the Enter that checked it does not press Next as well.
    expect(fireEvent.keyDown(screen.getByRole('button', { name: 'Next' }), { key: 'Enter', repeat: true })).toBe(false)
    await userEvent.keyboard('{Enter}')
    expect(await screen.findByRole('heading', { name: 'The second one' })).toBeInTheDocument()
    expect(box()).toHaveValue('')
    expect(box()).toHaveFocus()
  })

  it('gives a hint and a second go, then shows the working', async () => {
    const next = round({ question: question({ go: 2, notepad: true, hint: 'Multiply before you add.' }) })
    replies['POST /maths/answers'] = answered({ right: false, method: null, points: 0, again: true, next })
    await play(round({ question: question({ notepad: true }) }))
    await userEvent.keyboard('14{Enter}')
    expect(await screen.findByText('Multiply before you add.')).toBeInTheDocument()
    expect(screen.getByText('14')).toBeInTheDocument()
    expect(box()).toHaveValue('')
    expect(box()).toHaveFocus()
    replies['POST /maths/answers'] = answered({ right: false, points: 0 })
    await userEvent.keyboard('15{Enter}')
    expect(await screen.findByRole('heading', { name: 'Not this time.' })).toBeInTheDocument()
    expect(sent('POST /maths/answers')[1].body).toMatchObject({ go: 2, typed: '15' })
    expect(screen.getByText('4 × 2 = 8')).toBeInTheDocument()
    expect(screen.getByText(/Check it against your notepad/)).toBeInTheDocument()
  })

  it('keeps what was typed when the answer could not be marked, or did not send', async () => {
    replies['POST /maths/answers'] = answered({ right: null, note: 'Type a number, such as 24.', method: null, points: 0, again: true, next: round() })
    await play()
    await userEvent.keyboard('eleven{Enter}')
    expect(await screen.findByText('Type a number, such as 24.')).toBeInTheDocument()
    expect(box()).toHaveValue('eleven')
    replies['POST /maths/answers'] = new TypeError('offline')
    await userEvent.keyboard('{Enter}')
    expect(await screen.findByText('That didn’t send. Press Check to try again.')).toBeInTheDocument()
    expect(box()).toHaveValue('eleven')
  })

  it('shows how when asked, without calling it wrong', async () => {
    replies['POST /maths/answers'] = answered({ right: false, points: 0 })
    await play()
    await userEvent.click(screen.getByRole('button', { name: 'Show me how' }))
    expect(await screen.findByRole('heading', { name: 'Here’s how.' })).toBeInTheDocument()
    expect(sent('POST /maths/answers')[0].body).toMatchObject({ typed: null, showMe: true })
  })

  it('stacks fractions in the question and while one is typed', async () => {
    await play(round({ question: question({ ask: 'FRACTION', text: '{1/4} + {2/4} = ?' }) }))
    expect(screen.getByRole('heading', { name: '1 / 4 + 2 / 4 = ?' })).toBeInTheDocument()
    await userEvent.keyboard('1 3/4')
    expect(screen.getByText(/^That’s/)).toHaveTextContent('That’s 1 3/4')
  })

  it('is answered from choices with the keyboard alone', async () => {
    replies['POST /maths/answers'] = answered()
    await play(round({ question: question({ ask: 'CHOICE', text: 'Which is bigger?', choices: ['{1/2}', '{1/3}'] }) }))
    expect(screen.getAllByRole('radio')[0]).toHaveFocus()
    await userEvent.keyboard('{ArrowDown}{Enter}')
    await waitFor(() => expect(sent('POST /maths/answers')).toHaveLength(1))
    expect(sent('POST /maths/answers')[0].body).toMatchObject({ typed: '{1/3}' })
  })

  it('says when a skill has been got', async () => {
    replies['POST /maths/answers'] = answered({ became: 'GOT' })
    await play()
    await userEvent.keyboard('11{Enter}')
    expect(await screen.findByText(/Still know it in two weeks/)).toHaveTextContent('You’ve got What to do first!')
  })

  it('says nothing about a test until the end, then shows how to do each one missed', async () => {
    replies['POST /maths/answers'] = answered({
      right: null, method: null, points: 0,
      next: round({ kind: 'TEST', question: null, notepad: 1, marks: [mark(), mark({ typed: null, text: '900 ÷ 15 = ?' }), mark({ right: true, text: 'Right one' })] }),
    })
    await play(round({ kind: 'TEST' }))
    expect(screen.getByRole('button', { name: 'Skip it' })).toBeInTheDocument()
    await userEvent.keyboard('11{Enter}')
    expect(await screen.findByRole('heading', { name: '1 out of 3' })).toBeInTheDocument()
    const [first, skipped, ...others] = screen.getAllByRole('listitem').filter((item) => item.querySelector('details'))
    expect(first).toHaveTextContent('You put 36.')
    expect(skipped).toHaveTextContent('You didn’t answer this one.')
    expect(others).toEqual([])
    replies['POST /maths/rounds'] = round({ roundId: 'm2' })
    await userEvent.click(screen.getByRole('button', { name: 'Practise Long division' }))
    expect(sent('POST /maths/rounds')[0].body).toEqual({ kind: 'PRACTICE', skill: 'y6-long-division' })
    expect(await screen.findByRole('heading', { name: '3 + 4 × 2 = ?' })).toBeInTheDocument()
  })

  it('goes to where the round is now when it moved on somewhere else', async () => {
    replies['POST /maths/answers'] = new Response('{"message":"That round has moved on"}', { status: 409 })
    await play()
    replies['GET /maths/rounds/current'] = second
    await userEvent.keyboard('11{Enter}')
    expect(await screen.findByRole('heading', { name: 'The second one' })).toBeInTheDocument()
  })

  it('goes to the maths page when there is no round', async () => {
    replies['GET /maths/rounds/current'] = new Response(null, { status: 204 })
    open('/maths/round')
    expect(await screen.findByRole('heading', { name: 'Or choose one skill' })).toBeInTheDocument()
  })
})

const PICTURES: Omit<Picture, 'description'>[] = [
  { kind: 'BAR', numbers: [3, 8], labels: [] },
  { kind: 'CLOCK', numbers: [3, 40], labels: [] },
  { kind: 'RECTANGLE', numbers: [38, 3], labels: ['38 cm', '3 cm'] },
  { kind: 'TRIANGLE', numbers: [12, 6], labels: ['12 cm', '6 cm'] },
  { kind: 'PARALLELOGRAM', numbers: [12, 6], labels: ['12 cm', '6 cm'] },
  { kind: 'CUBOID', numbers: [10, 3, 6], labels: ['10 cm', '3 cm', '?'] },
  { kind: 'ANGLE', numbers: [140], labels: [] },
  { kind: 'LINE_ANGLES', numbers: [70, 60, 50], labels: ['70°', '60°', 'x'] },
  { kind: 'POINT_ANGLES', numbers: [100, 80, 180], labels: ['100°', '80°', 'x'] },
  { kind: 'TRIANGLE_ANGLES', numbers: [78, 78, 24], labels: ['78°', '78°', 'x'] },
  { kind: 'CROSSED_ANGLES', numbers: [40, 140, 40, 140], labels: ['40°', '', 'x', ''] },
  { kind: 'CHART', numbers: [5, 10, 25], labels: ['Cats', 'Dogs'] },
  { kind: 'PIE', numbers: [180, 120, 60], labels: ['Tennis', 'Dance', 'Football'] },
  { kind: 'GRID', numbers: [-4, 3], labels: [] },
]
it.each(PICTURES)('draws $kind with all its labels, and describes it', (picture) => {
  const { container } = render(<Drawing picture={{ ...picture, description: 'In words' }} />)
  const drawn = screen.getByRole('img', { name: 'In words' })
  for (const label of picture.labels.filter(Boolean)) expect(drawn).toHaveTextContent(label)
  expect(container.innerHTML).not.toMatch(/NaN|undefined|Infinity/)
})

it('rules a division between its rows and never shrinks a digit in it', () => {
  const { container } = render(<Layout layout={LAYOUT} />)
  expect(container.querySelectorAll('hr')).toHaveLength(1)
  expect(container.querySelector('.bw-working__small')).toBeNull()
  expect(container.querySelector('.bw-working__side')).not.toBeNull()
})

it('writes only what was carried, or swapped, small', () => {
  const { container } = render(<><Layout layout={'     1  9\n  +  1  3\n  ─────────\n     3  2\n     1   '} /><Layout layout={'     2 12\n     3  2\n  −  1  4\n  ─────────\n     1  8'} /></>)
  expect([...container.querySelectorAll('.bw-working__small')].map((line) => line.textContent?.trim())).toEqual(['1', '2 12'])
})

describe('explaining a skill', () => {
  beforeEach(() => { vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(() => undefined) })
  const verbs = (over: Partial<SkillQuestion> = {}): SkillQuestion => question({ key: 'g3-verbs', skill: 'Verbs', text: 'Which verb fits?', ...over })
  async function begin(first: SkillRound) {
    replies['GET /grammar/rounds/current'] = first
    replies['POST /grammar/answers'] = answered({ next: round({ question: verbs({ position: 1, text: 'Another one', fresh: true }) }) })
    open('/grammar/round')
    await screen.findByText('Verbs')
  }

  it('comes before the first question ever on it, once in the round', async () => {
    await begin(round({ question: verbs({ fresh: true }) }))
    expect(screen.getByRole('heading', { name: filmOf('g3-verbs')!.title })).toBeInTheDocument()
    expect(screen.getByText('New for you')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'How to spot it' })).toBeInTheDocument()
    expect(screen.queryByText('Which verb fits?')).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Now you try' }))
    expect(screen.getByRole('heading', { name: 'Which verb fits?' })).toBeInTheDocument()
    expect(box()).toHaveFocus()
    await userEvent.keyboard('11{Enter}')
    await userEvent.click(await screen.findByRole('button', { name: 'Next' }))
    expect(screen.getByRole('heading', { name: 'Another one' })).toBeInTheDocument()
  })

  it('can be asked for at any question, and what was typed is still there after', async () => {
    await begin(round({ question: verbs() }))
    await userEvent.keyboard('12')
    await userEvent.click(screen.getByRole('button', { name: 'Explain this' }))
    expect(screen.queryByText('New for you')).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Back to the question' }))
    expect(box()).toHaveValue('12')
    expect(calls.filter((call) => call.route.startsWith('POST'))).toEqual([])
  })

  it('is not offered in a test', async () => {
    await begin(round({ kind: 'TEST', question: verbs() }))
    expect(screen.queryByRole('button', { name: 'Explain this' })).not.toBeInTheDocument()
  })
})

describe('grammar', () => {
  const grammar = (over: Partial<SkillQuestion>) => round({ question: question({ skill: 'Adverbs', ...over }) })
  async function ask(over: Partial<SkillQuestion>) {
    replies['GET /grammar/rounds/current'] = grammar(over)
    replies['POST /grammar/answers'] = answered()
    open('/grammar/round')
    await screen.findByRole('button', { name: 'Check' })
  }
  const body = () => sent('POST /grammar/answers')[0].body

  it('has words clicked on, as many as there are to find', async () => {
    await ask({ text: 'Click on both adverbs.', ask: 'PICK', passage: 'She quickly and quietly left.', picks: 2 })
    expect(screen.getByRole('button', { name: 'She' })).toHaveFocus()
    await userEvent.click(screen.getByRole('button', { name: 'quietly' }))
    expect(screen.getByRole('button', { name: 'Check' })).toBeDisabled()
    await userEvent.click(screen.getByRole('button', { name: 'and' }))
    await userEvent.click(screen.getByRole('button', { name: 'quickly' }))
    expect(screen.getByRole('button', { name: 'quickly' })).toHaveAttribute('aria-pressed', 'false')
    await userEvent.click(screen.getByRole('button', { name: 'and' }))
    await userEvent.click(screen.getByRole('button', { name: 'quickly' }))
    await userEvent.click(screen.getByRole('button', { name: 'Check' }))
    expect(body()).toMatchObject({ typed: '1,3' })
  })

  it('moves the choice when there is only one word to find', async () => {
    await ask({ ask: 'PICK', passage: 'She left quietly.', picks: 1 })
    await userEvent.click(screen.getByRole('button', { name: 'left' }))
    await userEvent.click(screen.getByRole('button', { name: 'quietly.' }))
    expect(screen.getByRole('button', { name: 'left' })).toHaveAttribute('aria-pressed', 'false')
    await userEvent.click(screen.getByRole('button', { name: 'Check' }))
    expect(body()).toMatchObject({ typed: '2' })
  })

  it('gives them the sentence to put right, and keeps their try for a second go', async () => {
    const fix = { text: 'Put in the missing comma.', ask: 'FIX' as const, passage: 'After tea we played.' }
    await ask(fix)
    replies['POST /grammar/answers'] = answered({ right: false, method: null, points: 0, again: true, next: grammar({ ...fix, go: 2, hint: 'Where do you pause?' }) })
    const sentence = screen.getByRole('textbox', { name: 'Click into the sentence and put it right' })
    expect(sentence).toHaveValue('After tea we played.')
    expect(screen.getByRole('button', { name: 'Check' })).toBeDisabled()
    await userEvent.clear(sentence)
    await userEvent.type(sentence, 'After, tea we played.{Enter}')
    expect(body()).toMatchObject({ typed: 'After, tea we played.' })
    expect(await screen.findByText('Where do you pause?')).toBeInTheDocument()
    expect(screen.getByRole('textbox')).toHaveValue('After, tea we played.')
  })

  it('underlines the word being asked about', async () => {
    await ask({ text: 'What is the underlined word?', ask: 'CHOICE', choices: ['noun', 'verb'], passage: 'The dog [barked].' })
    expect(screen.getByText('barked').tagName).toBe('U')
    expect(screen.queryByText(/notepad/)).not.toBeInTheDocument()
  })
})

describe('what a grown-up decides', () => {
  it('puts the chosen topic first, and starts a round of it', async () => {
    replies['GET /home'] = { ...HOME, topic: { subject: 'GRAMMAR', key: 'g6-dashes', name: 'Dashes' } }
    replies['POST /grammar/rounds'] = round()
    open('/')
    await userEvent.click(await screen.findByRole('button', { name: 'Start this one' }))
    expect(sent('POST /grammar/rounds')[0].body).toEqual({ kind: 'PRACTICE', skill: 'g6-dashes' })
  })

  it('offers nothing to start after the finishing time', async () => {
    replies['GET /home'] = { ...HOME, closed: true }
    open('/')
    expect(await screen.findByRole('heading', { name: 'That’s it for today' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /start|play (new|the)|practise/i })).not.toBeInTheDocument()
  })

  it('says when a grown-up is only trying it, and throws the copy away at the end', async () => {
    localStorage.clear()
    replies['GET /home'] = { ...HOME, trying: true }
    replies['POST /sign-out'] = new Response(null, { status: 204 })
    open('/')
    expect(await screen.findByText('You’re trying this as Pip. Nothing you do here counts.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Finish' }))
    await waitFor(() => expect(sessionStorage.getItem('brainwave.child')).toBeNull())
    expect(sent('POST /sign-out')).toHaveLength(1)
  })
})
