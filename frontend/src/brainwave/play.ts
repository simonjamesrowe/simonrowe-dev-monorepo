import { createContext, useCallback, useContext, useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router-dom'

import { BrainwaveError, type PlayApi } from './api'
import type { Focus, Home, RoundKind } from './types'

export const PlayContext = createContext<PlayApi | null>(null)

export function usePlay(): PlayApi {
  const api = useContext(PlayContext)
  if (!api) throw new Error('No child is signed in')
  return api
}

export const HOME = ['home']
export const ROUND = ['round']
export const ALBUM = ['album']
export const MATHS = ['maths']
export const MATHS_ROUND = ['maths-round']
export const READING = ['reading']
export const READING_ROUND = ['reading-round']

export function useHome() {
  const api = usePlay()
  return useQuery({ queryKey: HOME, queryFn: api.home })
}

/** Starts a round and opens it. */
export function useStartRound() {
  const api = usePlay()
  const client = useQueryClient()
  const navigate = useNavigate()
  return useMutation({
    mutationFn: ({ kind = 'PRACTICE', focus = 'NEXT' }: { kind?: RoundKind; focus?: Focus }) => api.start(kind, focus),
    onSuccess: (round) => {
      client.setQueryData(ROUND, round)
      navigate('/round')
    },
  })
}

export function useMaths() {
  const api = usePlay()
  return useQuery({ queryKey: MATHS, queryFn: api.maths })
}

/** Starts maths, on one skill or a mixture, and opens it. */
export function useStartMaths() {
  const api = usePlay()
  const client = useQueryClient()
  const navigate = useNavigate()
  return useMutation({
    mutationFn: ({ kind = 'PRACTICE', skill }: { kind?: RoundKind; skill?: string }) => api.startMaths(kind, skill),
    onSuccess: (round) => {
      client.setQueryData(MATHS_ROUND, round)
      navigate('/maths/round')
    },
  })
}

export function useReading() {
  const api = usePlay()
  return useQuery({ queryKey: READING, queryFn: api.reading })
}

/** Opens a story: the one chosen, or the next one to read. */
export function useStartReading() {
  const api = usePlay()
  const client = useQueryClient()
  const navigate = useNavigate()
  return useMutation({
    mutationFn: ({ story }: { story?: string }) => api.startReading(story),
    onSuccess: (round) => {
      client.setQueryData(READING_ROUND, round)
      navigate('/reading/round')
    },
  })
}

/** Puts points on the total at the top as they are won. It is fetched afresh when a round ends. */
export function useAddPoints() {
  const client = useQueryClient()
  return useCallback((points: number) => {
    if (points) client.setQueryData<Home>(HOME, (held) => held && { ...held, week: held.week + points, today: held.today + points })
  }, [client])
}

/**
 * Sends one request at a time, however many times Enter is pressed. `onMoved` runs when the round
 * has moved on somewhere else, such as another tab.
 */
export function useSend(onMoved: () => Promise<void>) {
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const sending = useRef(false)
  const send = async (request: () => Promise<void>) => {
    if (sending.current) return
    sending.current = true
    setBusy(true)
    setMessage('')
    try {
      await request()
    } catch (error) {
      if (error instanceof BrainwaveError && error.status === 409) await onMoved()
      else setMessage(error instanceof BrainwaveError ? error.message : 'That didn’t send. Press Check to try again.')
    } finally {
      sending.current = false
      setBusy(false)
    }
  }
  return { send, busy, message, setMessage }
}
