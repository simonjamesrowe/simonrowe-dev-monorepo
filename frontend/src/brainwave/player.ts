import { useCallback, useEffect, useRef, useState } from 'react'

/**
 * One audio element for the whole app: Safari only lets an element play by itself after it has
 * been played by a click, so making a new one for each word would silence every word.
 */
let element: HTMLAudioElement | null = null
let turn = 0

export function stopSound() {
  turn++
  element?.pause()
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

/**
 * Reads a story aloud and says which sentence it has reached, or null when it has not started or
 * has finished. Pausing keeps the place.
 */
export function useReadAloud(fetchClip: (file: string) => Promise<Blob>, clip: string | null, startsMs: number[]) {
  const play = useClips(fetchClip)
  const [sentence, setSentence] = useState<number | null>(null)
  const [playing, setPlaying] = useState(false)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    const audio = sound()
    const reached = () => {
      if (audio.paused) return
      const now = audio.currentTime * 1000
      const next = startsMs.findIndex((start) => start > now)
      setSentence(Math.max(0, (next < 0 ? startsMs.length : next) - 1))
    }
    const started = () => setPlaying(true)
    const paused = () => setPlaying(false)
    const ended = () => {
      setPlaying(false)
      setSentence(null)
    }
    const events = { timeupdate: reached, play: started, pause: paused, ended }
    Object.entries(events).forEach(([name, listener]) => audio.addEventListener(name, listener))
    return () => Object.entries(events).forEach(([name, listener]) => audio.removeEventListener(name, listener))
  }, [startsMs])

  const readFrom = useCallback((from: number) => {
    if (!clip) return
    setFailed(false)
    setSentence(from)
    play(clip, startsMs[from]).catch(() => setFailed(true))
  }, [clip, play, startsMs])

  return { sentence, playing, failed, readFrom, pause: stopSound }
}
