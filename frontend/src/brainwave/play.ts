import { createContext, useContext } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router-dom'

import type { PlayApi } from './api'
import type { Focus, RoundKind } from './types'

export const PlayContext = createContext<PlayApi | null>(null)

export function usePlay(): PlayApi {
  const api = useContext(PlayContext)
  if (!api) throw new Error('No child is signed in')
  return api
}

export const HOME = ['home']
export const ROUND = ['round']
export const ALBUM = ['album']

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
