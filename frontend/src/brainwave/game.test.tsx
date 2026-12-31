import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { App } from './App'
import type { Answered, Home, Question, RoundView } from './types'

const HOME: Home = {
  childId: 'pip', nickname: 'Pip', mascot: 'fox', year: 3, week: 40, today: 40, dailyLimit: 150, best: 0,
  words: [
    { text: 'disappear', tricky: 'pp', state: 'GOT', rightToday: true, clip: 'a.mp3', wordStartMs: 4000 },
    { text: 'strength', tricky: 'ngth', state: 'NEED', rightToday: false, clip: null, wordStartMs: 0 },
  ],
  again: 0, got: 1, shiny: 0, suggestion: 'SCHOOL', testSize: 10,
  league: [
    { childId: 'zig', nickname: 'Ziggy', mascot: 'owl', year: 6, points: 60, days: 2 },
    { childId: 'pip', nickname: 'Pip', mascot: 'fox', year: 3, points: 40, days: 1 },
  ],
  winners: [], playNext: ['SPELLING', 'MATHS', 'READING'], topic: null, closed: false, trying: false,
}
const question = (over: Partial<Question> = {}): Question => ({
  position: 0, go: 1, why: 'SCHOOL', sentence: 'Watch the rabbit _____.', clip: 'a.mp3', wordStartMs: 4000,
  show: null, tricky: null, spaced: false, ...over,
})
const round = (over: Partial<RoundView> = {}): RoundView => ({
  roundId: 'r1', kind: 'PRACTICE', total: 2, question: question(), marks: [], points: 0, ...over,
})
const answered = (over: Partial<Answered>): Answered => ({
  right: true, text: 'disappear', tricky: 'pp', typed: 'disappear', points: 10, shiny: false, again: false,
  next: round({ question: question({ position: 1, sentence: 'The second _____.' }) }), ...over,
})

type Reply = unknown | Response | ((body: unknown) => unknown)
let replies: Record<string, Reply>
let calls: { route: string; body: unknown; session: string | null }[]
let plays: { src: string; from: number }[]

beforeEach(() => {
  calls = []
  plays = []
  replies = {
    'GET /who': [{ childId: 'pip', nickname: 'Pip', mascot: 'fox', year: 3, choosing: false }, { childId: 'zig', nickname: 'Ziggy', mascot: 'owl', year: 6, choosing: false }],
    'GET /home': HOME,
    'GET /praise': [],
    'POST /praise/p1/seen': new Response(null, { status: 204 }),
    'GET /reading': { next: null, fresh: [], read: [], finished: 0 },
    'GET /clips/a.mp3': new Response('sound'),
    'POST /sign-out': new Response(null, { status: 204 }),
  }
  vi.stubGlobal('fetch', vi.fn(async (path: string, init: RequestInit = {}) => {
    const route = `${init.method ?? 'GET'} ${path.replace('/api/brainwave/play', '')}`
    const body = typeof init.body === 'string' ? JSON.parse(init.body) : undefined
    calls.push({ route, body, session: new Headers(init.headers).get('X-Brainwave-Session') })
    const reply = replies[route]
    const made = typeof reply === 'function' ? await (reply as (body: unknown) => unknown)(body) : reply
    if (made instanceof Response) return made.clone()
    if (made === undefined) throw new Error(`Unexpected ${route}`)
    return new Response(JSON.stringify(made))
  }))
  vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: () => 'blob:word', revokeObjectURL: () => undefined }))
  // jsdom plays nothing, so loading is announced at once and each play is written down.
  vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(() => undefined)
  vi.spyOn(HTMLMediaElement.prototype, 'play').mockImplementation(function (this: HTMLMediaElement) {
    plays.push({ src: this.src, from: this.currentTime })
    return Promise.resolve()
  })
  vi.spyOn(HTMLMediaElement.prototype, 'src', 'set').mockImplementation(function (this: HTMLMediaElement) {
    queueMicrotask(() => this.onloadedmetadata?.(new Event('loadedmetadata')))
  })
})
afterEach(() => {
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  localStorage.clear()
  sessionStorage.clear()
})

function open(path = '/', { laptop = true, child = true } = {}) {
  if (laptop) localStorage.setItem('brainwave.laptop', 'laptop-token')
  if (child) sessionStorage.setItem('brainwave.child', 'child-token')
  return render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>)
}
const refused = (status: number, message: string) => new Response(JSON.stringify({ message }), { status })
const sent = (route: string) => calls.filter((call) => call.route === route)

describe('choosing who is playing', () => {
  it('sends a laptop nobody has set up to a grown-up, and asks the server nothing', () => {
    open('/', { laptop: false, child: false })
    expect(screen.getByRole('heading', { name: 'This laptop isn’t set up yet' })).toBeInTheDocument()
    expect(calls).toEqual([])
  })

  it('signs a child in with three pictures, using the laptop’s token, then plays with the child’s', async () => {
    replies['POST /sign-in'] = { token: 'new-child' }
    open('/', { child: false })
    await userEvent.click(await screen.findByRole('button', { name: 'Pip' }))
    for (const picture of ['moon', 'socks', 'pizza']) await userEvent.click(screen.getByRole('button', { name: picture }))
    expect(await screen.findByRole('heading', { name: 'Got 1. Need 1.' })).toBeInTheDocument()
    expect(sent('POST /sign-in')[0]).toMatchObject({ body: { childId: 'pip', pictures: ['moon', 'socks', 'pizza'] }, session: 'laptop-token' })
    expect(sent('GET /home')[0].session).toBe('new-child')
    expect(sessionStorage.getItem('brainwave.child')).toBe('new-child')
  })

  it('lets a child choose their own pictures the first time, and checks they can remember them', async () => {
    replies['GET /who'] = [{ childId: 'pip', nickname: 'Pip', mascot: 'fox', year: 3, choosing: true }]
    replies['POST /pictures'] = { token: 'new-child' }
    open('/', { child: false })
    await userEvent.click(await screen.findByRole('button', { name: 'Pip' }))
    const tap = async (...names: string[]) => {
      for (const name of names) await userEvent.click(screen.getByRole('button', { name }))
    }
    await tap('moon', 'socks', 'pizza')
    expect(screen.getByRole('img', { name: 'Chosen: moon, socks, pizza' })).toHaveTextContent('🌙🧦🍕')
    await tap('Yes, I’ll remember', 'moon', 'pizza', 'socks')
    expect(screen.getByText('Those weren’t the same three. Choose again.')).toBeInTheDocument()
    expect(sent('POST /pictures')).toHaveLength(0)

    await tap('ball', 'ball', 'moon', 'Choose different ones', 'moon', 'socks', 'pizza', 'Yes, I’ll remember')
    expect(screen.queryByText('🌙🧦🍕')).not.toBeInTheDocument()
    await tap('moon', 'socks', 'pizza')
    expect(await screen.findByRole('heading', { name: 'Got 1. Need 1.' })).toBeInTheDocument()
    expect(sent('POST /pictures')).toMatchObject([{ body: { childId: 'pip', pictures: ['moon', 'socks', 'pizza'] }, session: 'laptop-token' }])
  })

  it('moves to choosing when a grown-up has just let the child choose again', async () => {
    replies['POST /sign-in'] = () => {
      replies['GET /who'] = [{ childId: 'pip', nickname: 'Pip', mascot: 'fox', year: 3, choosing: true }]
      return refused(409, 'It’s time to choose new secret pictures.')
    }
    open('/', { child: false })
    await userEvent.click(await screen.findByRole('button', { name: 'Pip' }))
    for (const picture of ['moon', 'moon', 'moon']) await userEvent.click(screen.getByRole('button', { name: picture }))
    expect(await screen.findByRole('heading', { name: 'Choose three secret pictures' })).toBeInTheDocument()
    expect(screen.getByText('It’s time to choose new secret pictures.')).toBeInTheDocument()
  })

  it('says why the pictures were refused and starts them again', async () => {
    replies['POST /sign-in'] = refused(403, 'Those are not your pictures')
    open('/', { child: false })
    await userEvent.click(await screen.findByRole('button', { name: 'Ziggy' }))
    for (const picture of ['moon', 'moon', 'moon']) await userEvent.click(screen.getByRole('button', { name: picture }))
    expect(await screen.findByText('Those are not your pictures')).toBeInTheDocument()
    expect(screen.getByRole('img', { name: '0 of 3 picked' })).toBeInTheDocument()
  })

  it('goes back to choosing when the child’s session has ended', async () => {
    replies['GET /home'] = refused(401, 'Sign in again')
    open()
    expect(await screen.findByRole('heading', { name: 'Who’s playing?' })).toBeInTheDocument()
    expect(sessionStorage.getItem('brainwave.child')).toBeNull()
    expect(localStorage.getItem('brainwave.laptop')).toBe('laptop-token')
  })

  it('never shows the next child what the last one saw', async () => {
    replies['POST /sign-in'] = { token: 'zig-token' }
    open()
    await userEvent.click(await screen.findByRole('button', { name: 'Pip, change player' }))
    await userEvent.click(await screen.findByRole('button', { name: 'Ziggy' }))
    replies['GET /home'] = () => new Promise(() => undefined)
    for (const picture of ['moon', 'socks', 'pizza']) await userEvent.click(screen.getByRole('button', { name: picture }))
    expect(await screen.findByRole('status')).toHaveTextContent('Loading…')
    expect(screen.queryByText('Got 1. Need 1.')).not.toBeInTheDocument()
  })
})

describe('home', () => {
  it('always has something to play, even with no school words', async () => {
    replies['GET /home'] = { ...HOME, words: [], suggestion: 'NEW' }
    replies['POST /rounds'] = round()
    open()
    await userEvent.click(await screen.findByRole('button', { name: 'Give me new words' }))
    expect(sent('POST /rounds')[0].body).toEqual({ kind: 'PRACTICE', focus: 'NEW' })
    expect(await screen.findByRole('textbox', { name: 'Your spelling' })).toBeInTheDocument()
  })

  it('says so when a round cannot start yet', async () => {
    replies['POST /rounds'] = refused(409, 'The words are still being recorded. Try again in a few minutes.')
    open()
    await userEvent.click(await screen.findByRole('button', { name: 'Practise the 1 left today' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('still being recorded')
  })
})

describe('a round', () => {
  const box = () => screen.getByRole('textbox', { name: 'Your spelling' })
  const play = async (first: RoundView = round()) => {
    replies['GET /rounds/current'] = first
    open('/round')
    await screen.findByRole('textbox', { name: 'Your spelling' })
  }

  it('says the word, takes the keyboard, and moves on with Enter', async () => {
    replies['POST /answers'] = answered({})
    await play()
    await waitFor(() => expect(plays).toHaveLength(1))
    await userEvent.keyboard('Disappear')
    expect(box()).toHaveTextContent('disappear')
    await userEvent.keyboard('{Enter}')
    expect(await screen.findByRole('heading', { name: 'Got it first go! 10 points.' })).toBeInTheDocument()
    expect(screen.getByText('50 pts')).toBeInTheDocument()
    expect(sent('POST /answers')[0].body).toEqual({ roundId: 'r1', position: 0, go: 1, typed: 'disappear' })
    await userEvent.keyboard('{Enter}')
    expect(await screen.findByText('The second _____.')).toBeInTheDocument()
    expect(box()).toHaveTextContent('')
    await waitFor(() => expect(plays).toHaveLength(2))
  })

  it('says it again with Space, and just the word from where the word starts', async () => {
    await play()
    await waitFor(() => expect(plays).toHaveLength(1))
    await userEvent.keyboard('dis ')
    await waitFor(() => expect(plays).toHaveLength(2))
    expect(box()).toHaveTextContent('dis')
    await userEvent.click(screen.getByRole('button', { name: 'Just the word' }))
    await waitFor(() => expect(plays[2]?.from).toBe(4))
    // The mouse press left the keyboard with the word: Enter checks, and does not press the button.
    replies['POST /answers'] = answered({})
    await userEvent.keyboard('{Enter}')
    expect(sent('POST /answers')).toHaveLength(1)
  })

  it('shows a wrong answer beside the word, hides it while typing, and takes a second go', async () => {
    replies['POST /answers'] = answered({
      right: false, typed: 'dissapear', points: 0, again: true, next: round({ question: question({ go: 2 }) }),
    })
    await play()
    await userEvent.keyboard('dissapear{Enter}')
    expect(await screen.findByText('It’s spelt')).toBeInTheDocument()
    await userEvent.keyboard('d')
    expect(screen.queryByText('It’s spelt')).not.toBeInTheDocument()
    replies['POST /answers'] = answered({ points: 5 })
    await userEvent.keyboard('isappear{Enter}')
    expect(await screen.findByRole('heading', { name: 'Got it. 5 points.' })).toBeInTheDocument()
    expect(sent('POST /answers')[1].body).toMatchObject({ go: 2, typed: 'disappear' })
    // It was said once, when it was first asked.
    expect(plays).toHaveLength(1)
  })

  it('sends one answer however often Enter is pressed, and does not skip past the result', async () => {
    let finish: (value: Answered) => void = () => undefined
    replies['POST /answers'] = () => new Promise((resolve) => { finish = resolve })
    await play()
    await userEvent.keyboard('disappear{Enter}{Enter}{Enter}')
    await waitFor(() => expect(sent('POST /answers')).toHaveLength(1))
    await act(async () => finish(answered({})))
    await screen.findByRole('heading', { name: /Got it first go/ })
    fireEvent.keyDown(document.activeElement!, { key: 'Enter', repeat: true })
    expect(screen.getByRole('heading', { name: /Got it first go/ })).toBeInTheDocument()
  })

  it('keeps the word when the answer did not send', async () => {
    replies['POST /answers'] = () => { throw new TypeError('offline') }
    await play()
    await userEvent.keyboard('disappear{Enter}')
    expect(await screen.findByText('That didn’t send. Press Check to try again.')).toBeInTheDocument()
    expect(box()).toHaveTextContent('disappear')
  })

  it('goes to where the round is now when it moved on somewhere else', async () => {
    replies['POST /answers'] = refused(409, 'That round has moved on')
    await play()
    replies['GET /rounds/current'] = round({ question: question({ position: 1, sentence: 'Somewhere _____.' }) })
    await userEvent.keyboard('disappear{Enter}')
    expect(await screen.findByText('Somewhere _____.')).toBeInTheDocument()
  })

  it('shows a word it cannot say, then covers it', async () => {
    await play(round({ question: question({ clip: null, show: 'strength', tricky: 'ngth' }) }))
    expect(screen.getByText('Take a good look. When you start typing, the word hides.')).toBeInTheDocument()
    await userEvent.keyboard('s')
    expect(screen.queryByText('ngth')).not.toBeInTheDocument()
    expect(plays).toEqual([])
    expect(screen.queryByRole('button', { name: /sounded wrong/ })).not.toBeInTheDocument()
  })

  it('types a space, rather than repeating the word, when the answer has one', async () => {
    await play(round({ question: question({ spaced: true }) }))
    await waitFor(() => expect(plays).toHaveLength(1))
    await userEvent.keyboard('ice cream')
    expect(box()).toHaveTextContent('ice cream')
    expect(plays).toHaveLength(1)
  })

  it('skips a word that sounded wrong', async () => {
    replies['POST /wrong-sound'] = round({ question: question({ position: 1, sentence: 'The second _____.' }) })
    await play()
    await userEvent.click(screen.getByRole('button', { name: /That sounded wrong/ }))
    expect(await screen.findByText('The second _____.')).toBeInTheDocument()
    expect(sent('POST /wrong-sound')[0].body).toEqual({ roundId: 'r1', position: 0 })
  })

  it('says nothing about a test until the end, then marks it', async () => {
    await play(round({ kind: 'TEST', total: 1, question: question({ why: null }) }))
    replies['POST /answers'] = answered({
      right: null, text: null, tricky: null, typed: null, points: 0,
      next: round({
        kind: 'TEST', total: 1, question: null, points: 0,
        marks: [{ text: 'yacht', tricky: 'ach', typed: 'yot', right: false, state: 'NEED' }],
      }),
    })
    await userEvent.keyboard('yot{Enter}')
    expect(await screen.findByRole('heading', { name: '0 out of 1' })).toBeInTheDocument()
    const wrong = within(screen.getByRole('table'))
    expect(wrong.getByRole('row', { name: 'yot yacht' })).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: 'Practise your school words' })).toBeInTheDocument()
  })

  it('goes home when there is no round', async () => {
    replies['GET /rounds/current'] = new Response(null, { status: 204 })
    open('/round')
    expect(await screen.findByRole('heading', { name: 'Got 1. Need 1.' })).toBeInTheDocument()
  })
})

it('pages the album and keeps what is not won hidden behind its number', async () => {
  replies['GET /album'] = {
    band: '3-4', extras: [{ number: 41, text: 'unlucky', tricky: null, state: 'SHINY', misses: 0 }],
    list: Array.from({ length: 40 }, (_, index) => index === 0
      ? { number: 1, text: 'accident', tricky: 'cc', state: 'GOT', misses: 0 }
      : { number: index + 1, text: null, tricky: null, state: 'NEED', misses: 0 }),
  }
  open('/album')
  expect(await screen.findByRole('heading', { name: '1 got. 39 to go.' })).toBeInTheDocument()
  expect(screen.getAllByText('Need')).toHaveLength(31)
  await userEvent.click(screen.getByRole('button', { name: 'Extra words (1)' }))
  expect(screen.getByText('unlucky')).toBeInTheDocument()
})

it('puts level scores in the same place', async () => {
  replies['GET /home'] = { ...HOME, league: HOME.league.map((row) => ({ ...row, points: 40 })) }
  open('/league')
  const rows = within((await screen.findAllByRole('table'))[0]).getAllByRole('row').slice(1)
  expect(rows.map((row) => within(row).getAllByRole('cell')[0].textContent)).toEqual(['1', '1'])
})

describe('a well done from a grown-up', () => {
  const praise = { id: 'p1', text: 'I’m so proud of you! Twelve new words.', signed: 'Grandma' }

  it('pops up once, one at a time, and tells the server it was seen', async () => {
    replies['GET /praise'] = [praise, { id: 'p2', text: 'Keep going', signed: 'Alex' }]
    replies['POST /praise/p1/seen'] = () => {
      replies['GET /praise'] = [{ id: 'p2', text: 'Keep going', signed: 'Alex' }]
      return new Response(null, { status: 204 })
    }
    open()
    const card = await screen.findByRole('dialog', { name: 'I’m so proud of you!' })
    expect(card).toHaveTextContent('Twelve new words.')
    expect(card).toHaveTextContent('From Grandma')
    expect(screen.queryByText('Keep going')).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Thank you!' }))
    expect(await screen.findByRole('dialog', { name: 'Keep going' })).toBeInTheDocument()
    expect(sent('POST /praise/p1/seen')).toHaveLength(1)
  })

  it('stays in the corner during a round, leaving the answer box alone', async () => {
    replies['GET /rounds/current'] = round()
    replies['GET /praise'] = [praise]
    open('/round')
    expect(await screen.findByText('From Grandma')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('waits until a timed paper is over', async () => {
    replies['GET /praise'] = [praise]
    replies['GET /papers/current'] = () => new Promise(() => undefined)
    open('/sats/paper')
    await waitFor(() => expect(sent('GET /praise')).toHaveLength(1))
    expect(screen.queryByText('From Grandma')).not.toBeInTheDocument()
  })
})
