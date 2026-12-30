import { createContext, useCallback, useContext, useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router-dom'

import { BrainwaveError, type PlayApi } from './api'
import type { Course, Focus, Home, PaperKind, RoundKind } from './types'

export const PlayContext = createContext<PlayApi | null>(null)

export function usePlay(): PlayApi {
  const api = useContext(PlayContext)
  if (!api) throw new Error('No child is signed in')
  return api
}

export const HOME = ['home']
export const ROUND = ['round']
export const ALBUM = ['album']
export const SKILLS = (course: Course) => ['skills', course]
export const SKILL_ROUND = (course: Course) => ['skill-round', course]
export const PAPERS = ['papers']
export const PAPER = ['paper']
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
    mutationFn: ({ kind = 'PRACTICE', focus = 'NEXT', pattern }: { kind?: RoundKind; focus?: Focus; pattern?: string }) =>
      api.start(kind, focus, pattern),
    onSuccess: (round) => {
      client.setQueryData(ROUND, round)
      navigate('/round')
    },
  })
}

export function useSkills(course: Course) {
  const api = usePlay()
  return useQuery({ queryKey: SKILLS(course), queryFn: () => api.skills(course) })
}

/** Starts maths or grammar, on one skill or a mixture, and opens it. */
export function useStartSkills(course: Course) {
  const api = usePlay()
  const client = useQueryClient()
  const navigate = useNavigate()
  return useMutation({
    mutationFn: ({ kind = 'PRACTICE', skill }: { kind?: RoundKind; skill?: string }) => api.startSkills(course, kind, skill),
    onSuccess: (round) => {
      client.setQueryData(SKILL_ROUND(course), round)
      navigate(`/${course}/round`)
    },
  })
}

export function usePapers() {
  const api = usePlay()
  return useQuery({ queryKey: PAPERS, queryFn: api.papers })
}

/** Starts a timed paper and opens it. */
export function useStartPaper() {
  const api = usePlay()
  const client = useQueryClient()
  const navigate = useNavigate()
  return useMutation({
    mutationFn: ({ kind, full }: { kind: PaperKind; full: boolean }) => api.startPaper(kind, full),
    onSuccess: (paper) => {
      client.setQueryData(PAPER, paper)
      navigate('/sats/paper')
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
