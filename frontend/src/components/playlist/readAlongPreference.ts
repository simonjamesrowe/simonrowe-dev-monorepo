import { useCallback, useSyncExternalStore } from 'react'

/**
 * Whether the player shows the text being heard in place of the artwork (the phone sheet) or
 * as a page of its own (the playlist page on a wide screen). One choice for both, kept in local
 * storage, and shared as module state so every player on the page agrees the moment it changes:
 * the docked bar's sheet and the playlist page's card can both be mounted at once.
 */
const KEY = 'narration-read-along'

const listeners = new Set<() => void>()
let cached: boolean | null = null

function read(): boolean {
  if (cached === null) {
    try {
      cached = window.localStorage.getItem(KEY) === 'on'
    } catch {
      cached = false
    }
  }
  return cached
}

function write(on: boolean) {
  cached = on
  try {
    window.localStorage.setItem(KEY, on ? 'on' : 'off')
  } catch {
    // Private browsing: the choice lasts until the page closes.
  }
  for (const listener of listeners) listener()
}

function subscribe(listener: () => void) {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

export function useReadAlongPreference(): [boolean, (on: boolean) => void] {
  const reading = useSyncExternalStore(subscribe, read, () => false)
  const setReading = useCallback((on: boolean) => write(on), [])
  return [reading, setReading]
}

/** For tests: forget the cached value, so the next read comes from local storage again. */
export function resetReadAlongPreference() {
  cached = null
}
