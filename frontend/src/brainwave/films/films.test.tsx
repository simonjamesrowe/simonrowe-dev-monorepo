import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createHash } from 'node:crypto'
import { readFileSync } from 'node:fs'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { App } from '../App'
import cues from './cues.json'
import { FilmArt } from './FilmArt'
import { FILMS, filmOf, progress, sceneAt } from './films'
import { LessonBoard } from './LessonBoard'
import { readLessons } from './lessonText'

const LESSONS = FILMS.filter((film) => film.lesson)
const VOICES = import.meta.glob('./voice/*.mp3', { query: '?url' })

describe('every film', () => {
  it.each(FILMS.filter((film) => !film.lesson))('$key is under a minute, has its voice, and can be drawn at every moment', (film) => {
    expect(VOICES[`./voice/${film.key}.mp3`]).toBeDefined()
    expect(film.starts).toHaveLength(film.scenes.length)
    expect(film.length).toBeLessThan(60)
    for (let time = 0; time <= film.length; time += 0.25) {
      const { container, unmount } = render(<FilmArt film={film.key} on={progress(film, time, false)} />)
      expect(container.innerHTML, `at ${time}`).not.toMatch(/NaN|undefined|Infinity/)
      unmount()
    }
  })

  it.each(LESSONS)('$key is under a minute, has its voice, and ends with everything on the board', (film) => {
    expect(VOICES[`./voice/${film.key}.mp3`]).toBeDefined()
    expect(film.starts).toHaveLength(film.scenes.length)
    expect(film.length).toBeLessThan(60)
    const board = (time: number, still = false) => renderToStaticMarkup(<LessonBoard film={film} time={time} still={still} />)
    for (let time = 0; time <= film.length; time += 0.5) {
      const drawn = board(time)
      expect(drawn, `at ${time}`).not.toMatch(/NaN|undefined|Infinity/)
      expect(drawn, `at ${time}`).not.toMatch(/[[\]{}|]/)
    }
    expect(board(film.length)).not.toMatch(/opacity:0(?!\.)|--on:0(?!\.)/)
    expect(film.scenes.join(' ')).not.toMatch(/[[\]{}|&]/)
  })

  it('says the words it shows', () => {
    // Fails when scripts.json or a lesson has been changed and make-voices.mjs has not been run since.
    const voice = { languageCode: 'en-AU', name: 'en-AU-Chirp3-HD-Achird' }
    for (const { key, scenes } of FILMS) {
      const words = createHash('sha256').update(JSON.stringify([voice, scenes])).digest('hex').slice(0, 16)
      expect((cues as Record<string, { words: string }>)[key].words, key).toBe(words)
    }
  })
})

describe('the grammar films', () => {
  /** The questions, by the skill they are about. */
  const asked = new Map<string, string[]>()
  for (const file of ['3-4', '5-6']) {
    const bank = readFileSync(`../backend/src/main/resources/brainwave/grammar/${file}.txt`, 'utf8')
    for (const skill of bank.split(/^== /m).slice(1)) {
      asked.set(skill.split(' | ')[0], [...skill.matchAll(/^- (.+?)(?: = .*)?$/gm)].map((line) => line[1]))
    }
  }
  const plain = (text: string) => text.replace(/[^a-z ]/gi, '').replace(/ +/g, ' ').trim().toLowerCase()

  it('explain every skill there are questions about, and nothing else', () => {
    expect(LESSONS.map((film) => film.key).sort()).toEqual([...asked.keys()].sort())
  })

  it('never give away the answer to a question', () => {
    const questions = new Set([...asked.values()].flat().map(plain).filter((text) => text.split(' ').length > 2))
    expect(questions.size).toBeGreaterThan(500)
    const written = LESSONS.flatMap(({ lesson }) => [...lesson!.examples, ...lesson!.boards.flatMap((board) => board.rows.map((row) => row.pieces))])
    expect(written.map((pieces) => plain(pieces.map((piece) => piece.text).join(''))).filter((text) => questions.has(text))).toEqual([])
  })

  it('say what is wrong with one that is not written properly', () => {
    const film = (rest: string) => () => readLessons(`== g | T\n! r\n? t\n\n${rest}`)
    expect(film('A {1}word.\n- {2}A word.')).toThrow('g: never says {2}')
    expect(film('A {1}word {1}twice.')).toThrow('has the number 1 twice')
    expect(film('A word.\nNot a line.')).toThrow('a line that means nothing')
    expect(() => readLessons('== g | T\n! r\n\nA word.')).toThrow('needs one line starting ?')
  })

  it('light a word up as it is said', () => {
    const [lesson] = readLessons('== g | T\n! r\n? t\n\nOne two {1}three four.\n- One [v:three]{1}')
    const film = { key: 'g', course: 'grammar' as const, title: 'T', scenes: lesson.scenes, starts: [0], length: 11.8, lesson }
    const lit = (time: number) => Number(/--on:([\d.]+)/.exec(renderToStaticMarkup(<LessonBoard film={film} time={time} still={false} />))![1])
    expect(lit(2)).toBe(0)
    expect(lit(9)).toBe(1)
  })
})

it('works out where each scene has got to', () => {
  const film = { starts: [0, 10], length: 20 }
  expect(sceneAt(film, 9.9)).toBe(0)
  expect(sceneAt(film, 10)).toBe(1)
  expect(progress(film, 5, false)(0, 0.25, 0.75)).toBe(0.5)
  expect(progress(film, 5, false)(1)).toBe(0)
  expect(progress(film, 15, false)(0)).toBe(1)
  expect(progress(film, 3, true)(0, 0.25, 0.75), 'all at once when less movement is wanted').toBe(1)
})

describe('watching one', () => {
  const calls: { route: string; body: unknown }[] = []
  beforeEach(() => {
    calls.length = 0
    sessionStorage.setItem('brainwave.child', 'child-token')
    vi.spyOn(HTMLMediaElement.prototype, 'play').mockImplementation(async function play(this: HTMLMediaElement) { fireEvent.play(this) })
    vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(function pause(this: HTMLMediaElement) { fireEvent.pause(this) })
    vi.stubGlobal('fetch', vi.fn(async (path: string, init: RequestInit = {}) => {
      calls.push({ route: `${init.method ?? 'GET'} ${path}`, body: init.body && JSON.parse(init.body as string) })
      return new Response(null, { status: 204 })
    }))
  })
  afterEach(() => {
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('shows the words as they are said, can be moved through, and leads to trying it', async () => {
    const film = filmOf('y3-clock')!
    const { container } = render(<MemoryRouter initialEntries={['/films/y3-clock']}><App /></MemoryRouter>)
    await userEvent.click(await screen.findByRole('button', { name: 'Watch the film' }))
    expect(screen.getByRole('button', { name: 'Pause' })).toBeInTheDocument()
    expect(screen.getByText(film.scenes[0])).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Pause' }))
    fireEvent.change(screen.getByRole('slider', { name: 'Move through the film' }), { target: { value: String(film.starts[2] + 0.5) } })
    expect(screen.getByText(film.scenes[2])).toBeInTheDocument()
    fireEvent.ended(container.querySelector('audio')!)
    expect(screen.getByRole('button', { name: 'Watch again' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Now you try' })).toHaveFocus()
    await userEvent.click(screen.getByRole('button', { name: 'Now you try' }))
    expect(calls.find((call) => call.route === 'POST /api/brainwave/play/maths/rounds')?.body).toEqual({ kind: 'PRACTICE', skill: 'y3-clock' })
  })
})
