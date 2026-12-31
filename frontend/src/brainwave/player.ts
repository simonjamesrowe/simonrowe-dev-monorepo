import { useCallback, useEffect, useRef } from 'react'

import { hush } from './sounds'

/**
 * One audio element for the whole app: Safari only lets an element play by itself after it has
 * been played by a click, so making a new one for each word would silence every word.
 */
let element: HTMLAudioElement | null = null
let turn = 0

export function stopSound() {
  turn++
  element?.pause()
  hush()
}

function sound() {
  element ??= new Audio()
  return element
}

function playUrl(url: string, fromMs: number) {
  const audio = sound()
  const mine = ++turn
  audio.pause()
  audio.src = url
  audio.onloadedmetadata = () => {
    if (mine !== turn) return
    if (fromMs > 0) audio.currentTime = fromMs / 1000
    // Refused until something on the page has been pressed. The button is still there to press.
    audio.play()?.catch(() => undefined)
  }
}

/**
 * Plays recordings by name. They need the session header, which an audio element cannot send, so
 * each is fetched once and kept until the page that asked for it goes.
 */
export function useClips(fetchClip: (file: string) => Promise<Blob>) {
  const held = useRef(new Map<string, Promise<string>>())

  const load = useCallback((file: string) => {
    let url = held.current.get(file)
    if (!url) {
      url = fetchClip(file).then((blob) => URL.createObjectURL(blob))
      url.catch(() => held.current.delete(file))
      held.current.set(file, url)
    }
    return url
  }, [fetchClip])

  useEffect(() => {
    const clips = held.current
    return () => {
      stopSound()
      clips.forEach((url) => { void url.then((made) => URL.revokeObjectURL(made)).catch(() => undefined) })
      clips.clear()
    }
  }, [])

  return useCallback(async (file: string, fromMs = 0) => {
    stopSound()
    const mine = turn
    const url = await load(file)
    // Another word was asked for, or the page went, while this one was on its way.
    if (mine === turn) playUrl(url, fromMs)
  }, [load])
}
