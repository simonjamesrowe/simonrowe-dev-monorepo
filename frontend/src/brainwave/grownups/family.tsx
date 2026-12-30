import { createContext, useContext, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import type { FamilyApi } from '../api'
import type { Family, FamilyChild } from '../types'

export const FamilyContext = createContext<FamilyApi | null>(null)

export function useFamilyApi(): FamilyApi {
  const api = useContext(FamilyContext)
  if (!api) throw new Error('No grown-up is signed in')
  return api
}

export const FAMILY = ['family']

export function useFamily() {
  const api = useFamilyApi()
  return useQuery({ queryKey: FAMILY, queryFn: api.family })
}

/** A change whose answer is the family as it now is. */
export function useFamilyChange<T>(change: (api: FamilyApi, input: T) => Promise<Family>, onDone?: () => void) {
  const api = useFamilyApi()
  const client = useQueryClient()
  return useMutation({
    mutationFn: (input: T) => change(api, input),
    onSuccess: (family) => {
      client.setQueryData(FAMILY, family)
      onDone?.()
    },
  })
}

/** The child being looked at, and the tabs to change them. */
export function useChildTabs(children: FamilyChild[]) {
  const [chosen, setChosen] = useState(children[0].id)
  const child = children.find((found) => found.id === chosen) ?? children[0]
  const tabs = (
    <div className="bw-tabs">
      {children.map((each) => (
        <button key={each.id} type="button" aria-pressed={each.id === child.id} onClick={() => setChosen(each.id)}>{each.nickname}</button>
      ))}
    </div>
  )
  return { child, tabs }
}

export const shortDay = (day: string) =>
  new Date(`${day}T12:00:00Z`).toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' })

/** The same as StoryShelf.LOW_WEEKS, which is when the reminder email starts. */
const LOW_WEEKS = 3

/** Children with fewer than three weeks of new stories, when there are more to approve. */
export const shortOfStories = (family: Family) =>
  family.children.filter((child) => child.storyWeeks < LOW_WEEKS && child.storiesWaiting > 0)
