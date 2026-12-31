import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { App } from '../App'
import type { Home, Paper, PaperQuestion, PapersOverview, SkillMark, StoryText } from '../types'

const HOME: Home = {
  childId: 'zig', nickname: 'Ziggy', mascot: 'owl', year: 6, week: 0, today: 0, dailyLimit: 150, best: 0, words: [],
  again: 0, got: 0, shiny: 0, suggestion: 'NEW', testSize: 20, league: [], winners: [], playNext: [], topic: null, closed: false, trying: false,
}
const PAPERS: PapersOverview = {
  papers: [{ kind: 'ARITHMETIC', title: 'Arithmetic', small: { questions: 12, minutes: 10 }, full: { questions: 36, minutes: 30 } }],
  sitting: null, results: [{ id: 'old', title: 'Reading', full: true, right: 30, total: 36, day: '2027-01-11' }],
}
const sum = (position: number, text: string, typed: string | null = null): PaperQuestion => ({
  skill: {
    position, go: 1, key: 'y6-x', skill: 'Column adding', fresh: false, notepad: true, text, picture: null, ask: 'NUMBER', choices: [], before: null, after: null,
    passage: null, picks: 0, hint: null,
  },
  reading: null, storyId: null, typed,
})
const paper = (over: Partial<Paper> = {}): Paper => ({
  id: 'p1', title: 'Arithmetic', full: false, secondsLeft: 600, stories: [], questions: [sum(0, 'One?'), sum(1, 'Two?'), sum(2, 'Three?')],
  marks: [], right: 0, total: 3, points: 0, ...over,
})
const mark: SkillMark = {
  key: 'y6-x', skill: 'Column adding', text: 'Two?', picture: null, before: null, after: null, passage: null, typed: null, right: false,
  state: 'NEED', method: { answer: '7', steps: ['3 + 4 = 7'], layout: null },
}
const MARKED = paper({ questions: [], secondsLeft: 0, right: 2, points: 20, marks: [{ skill: mark, reading: null, right: false }] })
const STORY: StoryText = { id: 's', title: 'The Kite', from: 'A tale', verse: false, paragraphs: [['Up it went.', 'It fell.']] }

let replies: Record<string, unknown>
let calls: { route: string; body: unknown }[]
beforeEach(() => {
  sessionStorage.setItem('brainwave.child', 'child-token')
  window.scrollTo = vi.fn()
  calls = []
  replies = {
    'GET /home': HOME, 'GET /papers': PAPERS, 'GET /papers/current': paper(), 'PUT /papers/p1/answers': new Response(null, { status: 204 }),
    'POST /papers/p1/finish': MARKED, 'POST /papers': paper(),
  }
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
  vi.useRealTimers()
  vi.unstubAllGlobals()
  sessionStorage.clear()
})
const open = (path: string) => render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>)
const answers = () => calls.filter((call) => call.route.startsWith('PUT')).map((call) => call.body)
const box = () => screen.getByRole('textbox', { name: 'Your answer' })
const sit = async () => {
  open('/sats/paper')
  await screen.findByText('Question 1')
}

describe('choosing a paper', () => {
  it('starts a short one or a full one, and shows how the last ones went', async () => {
    open('/sats')
    expect(await screen.findByText('12 questions, 10 minutes')).toBeInTheDocument()
    expect(screen.getAllByRole('link', { name: 'Reading' }).map((link) => link.getAttribute('href'))).toContain('/sats/paper/old')
    await userEvent.click(screen.getByRole('button', { name: 'Full paper' }))
    expect(calls.find((call) => call.route === 'POST /papers')?.body).toEqual({ kind: 'ARITHMETIC', full: true })
    expect(await screen.findByText('Question 1')).toBeInTheDocument()
  })

  it('is not there for a child who won’t sit them', async () => {
    replies['GET /home'] = { ...HOME, year: 3 }
    replies['GET /maths'] = replies['GET /grammar'] = { strands: [], got: 0, total: 1, testSize: 1 }
    replies['GET /reading'] = { next: null, fresh: [], read: [], finished: 0 }
    open('/sats')
    expect(await screen.findByRole('heading', { name: 'Ready to play?' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'SATs' })).not.toBeInTheDocument()
  })
})

describe('sitting a paper', () => {
  it('keeps every answer, and lets them go back and change one', async () => {
    await sit()
    await userEvent.type(box(), '12{Enter}')
    await waitFor(() => expect(answers()).toEqual([{ position: 0, typed: '12' }]))
    expect(screen.getByRole('heading', { name: 'Two?' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Question 1, answered' }))
    expect(box()).toHaveValue('12')
    await userEvent.clear(box())
    await userEvent.type(box(), '13{Enter}')
    await waitFor(() => expect(answers()).toHaveLength(2))
    expect(answers()[1]).toEqual({ position: 0, typed: '13' })
  })

  it('opens at the first question with no answer', async () => {
    replies['GET /papers/current'] = paper({ questions: [sum(0, 'One?', '4'), sum(1, 'Two?'), sum(2, 'Three?')] })
    open('/sats/paper')
    expect(await screen.findByRole('heading', { name: 'Two?' })).toBeInTheDocument()
  })

  it('says what is left before it is handed in, then shows what went wrong', async () => {
    await sit()
    await userEvent.type(box(), '12')
    await userEvent.click(screen.getByRole('button', { name: 'Hand it in' }))
    expect(screen.getByText('You haven’t answered 2 questions yet.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Go to the first one' }))
    expect(screen.getByRole('heading', { name: 'Two?' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Hand it in' }))
    await userEvent.click(screen.getByRole('button', { name: 'Hand it in and mark it' }))
    expect(await screen.findByRole('heading', { name: '2 out of 3' })).toBeInTheDocument()
    expect(screen.getByText('You didn’t answer this one.')).toBeInTheDocument()
    const order = calls.map((call) => call.route)
    expect(order.indexOf('PUT /papers/p1/answers')).toBeLessThan(order.indexOf('POST /papers/p1/finish'))
  })

  it('hands itself in when the time is up, with what was being typed', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    replies['GET /papers/current'] = paper({ secondsLeft: 2 })
    open('/sats/paper')
    await screen.findByText('Question 1')
    await userEvent.setup({ advanceTimers: vi.advanceTimersByTime }).type(box(), '5')
    await act(async () => { await vi.advanceTimersByTimeAsync(3000) })
    expect(await screen.findByRole('heading', { name: '2 out of 3' })).toBeInTheDocument()
    expect(answers()).toEqual([{ position: 0, typed: '5' }])
  })

  it('holds on to an answer that would not send, and sends it again', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    await sit()
    replies['PUT /papers/p1/answers'] = new TypeError('offline')
    await userEvent.setup({ advanceTimers: vi.advanceTimersByTime }).type(box(), '5')
    await act(async () => { await vi.advanceTimersByTimeAsync(1000) })
    expect(await screen.findByText('Not saved yet. Trying again…')).toBeInTheDocument()
    replies['PUT /papers/p1/answers'] = new Response(null, { status: 204 })
    await act(async () => { await vi.advanceTimersByTimeAsync(5000) })
    expect(screen.queryByText('Not saved yet. Trying again…')).not.toBeInTheDocument()
    expect(answers()[answers().length - 1]).toEqual({ position: 0, typed: '5' })
  })

  it('shows the marks when it was handed in somewhere else', async () => {
    await sit()
    replies['PUT /papers/p1/answers'] = new Response('{"message":"Time’s up"}', { status: 409 })
    replies['GET /papers/current'] = new Response(null, { status: 204 })
    replies['GET /papers/p1'] = MARKED
    await userEvent.type(box(), '5')
    expect(await screen.findByRole('heading', { name: '2 out of 3' }, { timeout: 3000 })).toBeInTheDocument()
  })

  it('has the story beside its questions, and a sentence chosen in it', async () => {
    const reading = { position: 0, go: 1, skill: 'Prove it', ask: 'SENTENCE' as const, text: 'Which sentence shows it flew?', choices: [], look: [], hint: null }
    replies['GET /papers/current'] = paper({ stories: [STORY], questions: [{ skill: null, reading, storyId: 's', typed: null }] })
    await sit()
    await userEvent.click(screen.getByText('Up it went.'))
    await waitFor(() => expect(answers()).toEqual([{ position: 0, typed: '0' }]), { timeout: 3000 })
  })
})
