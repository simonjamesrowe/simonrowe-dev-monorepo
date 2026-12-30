import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createHash } from 'node:crypto'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { App } from '../App'
import cues from './cues.json'
import { FilmArt } from './FilmArt'
import { FILMS, filmOf, progress, sceneAt } from './films'

const VOICES = import.meta.glob('./voice/*.mp3', { query: '?url' })

describe('every film', () => {
  it.each(FILMS)('$key is under a minute, has its voice, and can be drawn at every moment', (film) => {
    expect(VOICES[`./voice/${film.key}.mp3`]).toBeDefined()
    expect(film.starts).toHaveLength(film.scenes.length)
    expect(film.length).toBeLessThan(60)
    for (let time = 0; time <= film.length; time += 0.25) {
      const { container, unmount } = render(<FilmArt film={film.key} on={progress(film, time, false)} />)
      expect(container.innerHTML, `at ${time}`).not.toMatch(/NaN|undefined|Infinity/)
      unmount()
    }
  })

  it('says the words it shows', () => {
    // Fails when scripts.json has been changed and make-voices.mjs has not been run since.
    const voice = { languageCode: 'en-AU', name: 'en-AU-Chirp3-HD-Achird' }
    for (const { key, scenes } of FILMS) {
      const words = createHash('sha256').update(JSON.stringify([voice, scenes])).digest('hex').slice(0, 16)
      expect((cues as Record<string, { words: string }>)[key].words, key).toBe(words)
    }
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
