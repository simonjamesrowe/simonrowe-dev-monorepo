import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { App } from '../App'
import type { Cover, Home, ReadingAnswered, ReadingOverview, ReadingRound, StoryQuestion } from '../types'

const HOME: Home = {
  childId: 'pip', nickname: 'Pip', mascot: 'fox', year: 3, week: 40, today: 40, dailyLimit: 150, best: 0, words: [],
  again: 0, got: 0, shiny: 0, suggestion: 'NEW', testSize: 10, league: [], winners: [], playNext: ['READING', 'MATHS', 'SPELLING'],
}
const cover = (over: Partial<Cover> = {}): Cover => ({
  id: 'kite', title: 'The Kite', about: 'A kite that will not fly.', from: 'A new story', got: 0, questions: 12, ...over,
})
const SHELF: ReadingOverview = {
  next: cover(), fresh: [cover(), cover({ id: 'gate', title: 'The Gate' })],
  read: [cover({ id: 'fox', title: 'The Fox', got: 7 }), cover({ id: 'owl', title: 'The Owl', got: 12 })], finished: 1,
}
const question = (over: Partial<StoryQuestion> = {}): StoryQuestion => ({
  position: 0, go: 1, skill: 'Find it', ask: 'CHOICE', text: 'What fell?', choices: ['the hat', 'the kite'], hint: null, look: [], ...over,
})
const round = (over: Partial<ReadingRound> = {}): ReadingRound => ({
  roundId: 'r1', total: 4, question: question(), marks: [], points: 0,
  story: {
    id: 'kite', title: 'The Kite', from: 'A new story', verse: false, clip: 'kite.mp3', startsMs: [0, 2000, 5000],
    paragraphs: [['The kite fell.', 'Mia sighed.'], ['Up it went.']],
  }, ...over,
})
const second = round({ question: question({ position: 1, text: 'The second one' }) })
const answered = (over: Partial<ReadingAnswered> = {}): ReadingAnswered => ({
  right: true, note: null, answer: { answer: 'the kite', because: 'The first sentence says so.', evidence: [0] }, points: 20,
  finished: false, again: false, next: second, ...over,
})

let replies: Record<string, unknown>
let calls: { route: string; body: unknown }[]
let audio: HTMLAudioElement | null
let paused: boolean

beforeEach(() => {
  localStorage.setItem('brainwave.laptop', 'laptop-token')
  sessionStorage.setItem('brainwave.child', 'child-token')
  calls = []
  audio = null
  paused = true
  replies = { 'GET /home': HOME, 'GET /maths': { strands: [], got: 0, total: 1, testSize: 8 }, 'GET /reading': SHELF, 'GET /clips/kite.mp3': new Response('sound') }
  vi.stubGlobal('fetch', vi.fn(async (path: string, init: RequestInit = {}) => {
    const route = `${init.method ?? 'GET'} ${path.replace('/api/brainwave/play', '')}`
    calls.push({ route, body: typeof init.body === 'string' ? JSON.parse(init.body) : undefined })
    const reply = replies[route]
    if (reply instanceof Response) return reply.clone()
    if (reply === undefined) throw new Error(`Unexpected ${route}`)
    return new Response(JSON.stringify(reply))
  }))
  vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: () => 'blob:story', revokeObjectURL: () => undefined }))
  // jsdom plays nothing, so these say what a browser would.
  const media = HTMLMediaElement.prototype
  vi.spyOn(media, 'paused', 'get').mockImplementation(() => paused)
  vi.spyOn(media, 'pause').mockImplementation(function (this: HTMLMediaElement) {
    if (!paused) {
      paused = true
      this.dispatchEvent(new Event('pause'))
    }
  })
  vi.spyOn(media, 'play').mockImplementation(function (this: HTMLMediaElement) {
    audio = this as HTMLAudioElement
    paused = false
    this.dispatchEvent(new Event('play'))
    return Promise.resolve()
  })
  vi.spyOn(media, 'src', 'set').mockImplementation(function (this: HTMLMediaElement) {
    queueMicrotask(() => this.onloadedmetadata?.(new Event('loadedmetadata')))
  })
})
afterEach(() => {
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  localStorage.clear()
  sessionStorage.clear()
})

const open = (path: string) => render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>)
const sent = (route: string) => calls.filter((call) => call.route === route)
async function read(first: ReadingRound = round()) {
  replies['GET /reading/rounds/current'] = first
  open('/reading/round')
  await userEvent.click(await screen.findByRole('button', { name: 'I’ve read it' }))
}

describe('choosing a story', () => {
  it('offers the next one from home', async () => {
    replies['POST /reading/rounds'] = round()
    open('/')
    await userEvent.click(await screen.findByRole('button', { name: 'Read this story' }))
    expect(sent('POST /reading/rounds')[0].body).toEqual({ story: 'kite' })
    expect(await screen.findByRole('heading', { name: 'The Kite' })).toBeInTheDocument()
    expect(screen.queryByText('What fell?')).not.toBeInTheDocument()
  })

  it('shows this week’s others, and how far each one read has got', async () => {
    replies['POST /reading/rounds'] = round()
    open('/reading')
    const fresh = (await screen.findByRole('heading', { name: 'Also new this week' })).closest('section')!
    expect(within(fresh).getAllByRole('button')).toHaveLength(1)
    expect(screen.getByRole('heading', { name: 'Your bookshelf: 1 shiny' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /The Owl.*Shiny/ })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: /The Fox.*7 of 12 questions/ }))
    expect(sent('POST /reading/rounds')[0].body).toEqual({ story: 'fox' })
  })

  it('says so when no grown-up has approved one, and offers none from home', async () => {
    replies['GET /reading'] = { next: null, fresh: [], read: [], finished: 0 }
    open('/reading')
    expect(await screen.findByRole('heading', { name: 'Stories are on their way' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('link', { name: 'This week' }))
    expect(await screen.findByRole('button', { name: 'Start maths' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Reading' })).not.toBeInTheDocument()
  })
})

describe('listening', () => {
  it('marks the sentence being read, keeps the place when paused, and starts from a clicked one', async () => {
    replies['GET /reading/rounds/current'] = round()
    open('/reading/round')
    await userEvent.click(await screen.findByRole('button', { name: 'Read it to me' }))
    await screen.findByRole('button', { name: 'Pause' })
    act(() => {
      audio!.currentTime = 2.5
      audio!.dispatchEvent(new Event('timeupdate'))
    })
    expect(screen.getByText('Mia sighed.')).toHaveClass('bw-story__saying')
    expect(screen.getByText('The kite fell.')).not.toHaveClass('bw-story__saying')
    await userEvent.click(screen.getByRole('button', { name: 'Pause' }))
    await userEvent.click(screen.getByRole('button', { name: 'Carry on reading' }))
    await waitFor(() => expect(audio!.currentTime).toBe(2))
    await userEvent.click(screen.getByText('Up it went.'))
    await waitFor(() => expect(audio!.currentTime).toBe(5))
    act(() => { audio!.dispatchEvent(new Event('ended')) })
    expect(screen.getByRole('button', { name: 'Read it to me' })).toBeInTheDocument()
    expect(screen.getByText('Up it went.')).not.toHaveClass('bw-story__saying')
  })

  it('leaves the buttons out until it has been recorded', async () => {
    replies['GET /reading/rounds/current'] = round({ story: { ...round().story, clip: null, startsMs: [] } })
    open('/reading/round')
    await screen.findByRole('button', { name: 'I’ve read it' })
    expect(screen.queryByRole('button', { name: 'Read it to me' })).not.toBeInTheDocument()
  })
})

describe('the questions', () => {
  it('keeps the story beside the question, and shows why once it is right', async () => {
    replies['POST /reading/answers'] = answered()
    await read()
    expect(screen.getByRole('heading', { name: 'What fell?' })).toBeInTheDocument()
    expect(screen.getByText('Mia sighed.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Check' })).toBeDisabled()
    await userEvent.click(screen.getByRole('radio', { name: 'the kite' }))
    await userEvent.click(screen.getByRole('button', { name: 'Check' }))
    expect(await screen.findByRole('heading', { name: 'Got it first go! 20 points.' })).toBeInTheDocument()
    expect(sent('POST /reading/answers')[0].body).toEqual({ roundId: 'r1', position: 0, go: 1, typed: 'the kite', showMe: false })
    expect(screen.getByText('The first sentence says so.')).toBeInTheDocument()
    expect(screen.getByText('The kite fell.')).toHaveClass('bw-story__evidence')
    expect(screen.getByText('60 pts')).toBeInTheDocument()
    await userEvent.keyboard('{Enter}')
    expect(await screen.findByRole('heading', { name: 'The second one' })).toBeInTheDocument()
    expect(screen.getByText('The kite fell.')).not.toHaveClass('bw-story__evidence')
    expect(screen.getByRole('button', { name: 'Check' })).toBeDisabled()
  })

  it('points at the paragraph to read again for a second go', async () => {
    const next = round({ question: question({ go: 2, hint: 'Read the part marked in yellow again.', look: [1] }) })
    replies['POST /reading/answers'] = answered({ right: false, answer: null, points: 0, again: true, next })
    await read()
    await userEvent.click(screen.getByRole('radio', { name: 'the hat' }))
    await userEvent.click(screen.getByRole('button', { name: 'Check' }))
    expect(await screen.findByText(/Read the part marked in yellow again/)).toBeInTheDocument()
    expect(screen.getByText('Up it went.').closest('.bw-story__para')).toHaveClass('bw-story__look')
    expect(screen.getByText('The kite fell.').closest('.bw-story__para')).not.toHaveClass('bw-story__look')
    expect(screen.getByRole('radio', { name: 'the hat' })).not.toBeChecked()
  })

  it('takes a sentence of the story as an answer, with the mouse or the arrow keys', async () => {
    replies['POST /reading/answers'] = answered({ answer: { answer: 'Up it went.', because: 'It flew.', evidence: [2] } })
    await read(round({ question: question({ ask: 'SENTENCE', text: 'Which sentence shows it flew?', choices: [] }) }))
    expect(screen.getByText('Click on the sentence in the story.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('radio', { name: 'Mia sighed.' }))
    fireEvent.keyDown(screen.getByRole('radio', { name: 'Mia sighed.' }), { key: 'ArrowDown' })
    expect(screen.getByRole('radio', { name: 'Up it went.' })).toBeChecked()
    expect(screen.getByRole('radio', { name: 'Up it went.' })).toHaveFocus()
    await userEvent.click(screen.getByRole('button', { name: 'Check' }))
    await screen.findByText('It flew.')
    expect(sent('POST /reading/answers')[0].body).toMatchObject({ typed: '2' })
    expect(screen.queryByRole('radio')).not.toBeInTheDocument()
  })

  it('calls them lines in a poem', async () => {
    const { story } = round()
    await read(round({ story: { ...story, verse: true }, question: question({ ask: 'SENTENCE', choices: [] }) }))
    expect(screen.getByText('Click on the line of the poem.')).toBeInTheDocument()
  })

  it('keeps a word that could not be marked, to put right', async () => {
    replies['POST /reading/answers'] = answered({ right: null, note: 'That word isn’t in the story.', answer: null, again: true, points: 0, next: round() })
    await read(round({ question: question({ ask: 'WORD', text: 'Copy one word.', choices: [] }) }))
    const box = screen.getByRole('textbox', { name: 'Your word' })
    expect(box).toHaveFocus()
    await userEvent.type(box, 'kyte{Enter}')
    expect(await screen.findByText('That word isn’t in the story.')).toBeInTheDocument()
    expect(box).toHaveValue('kyte')
  })

  it('shows the answer when asked, and ends with what to look at again', async () => {
    const over = round({ question: null, points: 60, marks: [
      { skill: 'Find it', text: 'What fell?', typed: 'the kite', right: true, answer: answered().answer! },
      { skill: 'Prove it', text: 'Who sighed?', typed: null, right: false, answer: { answer: 'Mia', because: 'She was sad.', evidence: [1] } },
    ] })
    replies['POST /reading/answers'] = answered({ right: false, points: 0, next: over })
    replies['GET /reading'] = { ...SHELF, read: [cover({ got: 3 })] }
    await read()
    await userEvent.click(screen.getByRole('button', { name: 'Show me' }))
    expect(await screen.findByRole('heading', { name: 'Here’s the answer.' })).toBeInTheDocument()
    expect(sent('POST /reading/answers')[0].body).toMatchObject({ typed: null, showMe: true })
    await userEvent.click(screen.getByRole('button', { name: 'Finish' }))
    expect(await screen.findByText('1 of 2 right first go. 60 points added.')).toBeInTheDocument()
    expect(screen.getByText('Who sighed?')).toBeInTheDocument()
    expect(screen.queryByText('What fell?')).not.toBeInTheDocument()
    expect(await screen.findByText('You’ve got 3 of this story’s 12 questions.')).toBeInTheDocument()
    // Reading has just been played, so the next least played is offered.
    expect(screen.getByRole('link', { name: 'Do some maths' })).toBeInTheDocument()
  })

  it('says when that was the last of the story’s questions', async () => {
    replies['POST /reading/answers'] = answered({ finished: true })
    await read()
    await userEvent.click(screen.getByRole('radio', { name: 'the kite' }))
    await userEvent.click(screen.getByRole('button', { name: 'Check' }))
    expect(await screen.findByText(/That’s every question about this story/)).toBeInTheDocument()
  })
})
