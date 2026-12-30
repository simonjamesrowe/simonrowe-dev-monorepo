import { render } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { Cheer } from './Cheer'
import { chime, chimeFor, hush, setSoundsOn, tune, type Moment } from './sounds'

const MOMENTS: Moment[] = ['first', 'second', 'special', 'again', 'missed', 'finish']
let rung: number[]
let faded: number

/** Enough of the browser's own to see which notes are asked for. */
class FakeContext {
  currentTime = 5
  state = 'running'
  destination = {}
  createGain() {
    const gain = { value: 1, setValueAtTime: vi.fn(), exponentialRampToValueAtTime: vi.fn(), setTargetAtTime: () => { faded++ } }
    const node = { gain, connect: (to: unknown) => to }
    return node
  }
  createOscillator() {
    const frequency = { value: 0 }
    return { frequency, connect: (to: unknown) => to, start: () => rung.push(Math.round(frequency.value)), stop: vi.fn() }
  }
}

beforeEach(() => {
  rung = []
  faded = 0
  vi.stubGlobal('AudioContext', FakeContext)
})
afterEach(() => {
  hush()
  vi.unstubAllGlobals()
  localStorage.clear()
})

describe('the tunes', () => {
  it('are over before the next question is likely to be asked', () => {
    for (const moment of MOMENTS) {
      expect(Math.max(...tune(moment).map((note) => note.at + note.lasts)), moment).toBeLessThan(3)
    }
  })

  it('climb from one right answer to the next, and are soft for a wrong one', () => {
    const start = (question: number) => tune('first', question)[0].pitch
    expect([0, 1, 2, 3, 4].map(start)).toEqual([12, 14, 16, 17, 19])
    expect(start(5)).toBe(start(0))
    expect(tune('missed').every((note) => note.soft)).toBe(true)
    expect(tune('again').every((note) => note.soft)).toBe(true)
    expect(tune('first').some((note) => note.soft)).toBe(false)
  })

  it('say how an answer went, and say nothing when they asked to be shown', () => {
    const at = { go: 1, position: 0 }
    chimeFor({ right: false, again: false, gaveUp: true }, at)
    chimeFor({ right: false, again: false, gaveUp: true }, { ...at, go: 2 })
    expect(rung).toEqual([])
    chimeFor({ right: true, again: false }, at)
    expect(rung[0]).toBe(523)
    rung = []
    chimeFor({ right: false, again: false }, at)
    expect(rung[0]).toBe(392)
  })

  it('stop for a spoken word, and for each other', () => {
    chime('first')
    chime('missed')
    expect(faded).toBe(1)
    hush()
    expect(faded).toBe(2)
  })

  it('can be turned off, which is remembered', () => {
    setSoundsOn(false)
    chime('first')
    expect(rung).toEqual([])
    setSoundsOn(true)
    chime('first')
    expect(rung).not.toEqual([])
  })

  it('are missed out where the browser cannot make them', () => {
    vi.stubGlobal('AudioContext', undefined)
    expect(() => chime('first')).not.toThrow()
  })
})

it('sends the stars out in every direction', () => {
  const { container } = render(<QueryClientProvider client={new QueryClient()}><Cheer stars={8} /></QueryClientProvider>)
  const turns = [...container.querySelectorAll('i')].map((star) => star.style.getPropertyValue('--turn'))
  expect(new Set(turns).size).toBe(8)
  expect(container.querySelector('.bw-mascot')).not.toBeNull()
})
