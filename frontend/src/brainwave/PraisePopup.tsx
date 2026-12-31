import { useEffect } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useLocation } from 'react-router-dom'

import { Cheer } from './Cheer'
import { usePlay } from './play'
import { chime } from './sounds'
import type { Praise } from './types'

const PRAISE = ['praise']
const EVERY = 15_000

/** Opens it over the page, holding the keyboard. The tests' browser has no showModal. */
const show = (dialog: HTMLDialogElement | null) => {
  if (!dialog || dialog.open) return
  if (dialog.showModal) dialog.showModal()
  else dialog.setAttribute('open', '')
}

/**
 * A "well done" from a grown-up. In the middle of a round it waits in the corner without a sound
 * and without taking the keyboard, so it never spoils an answer. During a timed paper it is held
 * back until the child leaves the page.
 */
export function PraisePopup() {
  const api = usePlay()
  const client = useQueryClient()
  const { pathname } = useLocation()
  const waiting = useQuery({ queryKey: PRAISE, queryFn: api.praise, refetchInterval: EVERY, refetchOnWindowFocus: true })
  const seen = useMutation({
    mutationFn: async (id: string) => {
      // One asked for a moment ago would bring it back.
      await client.cancelQueries({ queryKey: PRAISE })
      client.setQueryData<Praise[]>(PRAISE, (held) => held?.filter((each) => each.id !== id))
      await api.praiseSeen(id)
    },
  })
  const next = pathname.startsWith('/sats/paper') ? undefined : waiting.data?.[0]
  const busy = /\/round$|^\/films|^\/words/.test(pathname)
  const id = next?.id
  useEffect(() => {
    if (id && !busy) chime('finish')
  }, [id, busy])
  if (!next) return null

  const [, first, rest] = /^(.{1,40}?[.!?])\s+(.+)$/s.exec(next.text) ?? ['', next.text, '']
  const close = () => seen.mutate(next.id)
  const words = (
    <>
      <p className="bw-praised__first" id="bw-praised">{first}</p>
      {rest && <p>{rest}</p>}
      <p><b>From {next.signed}</b></p>
      <button type="button" className="bw-btn" onClick={close}>Thank you!</button>
    </>
  )
  if (busy) return <div className="bw-praised bw-praised--corner" role="status">{words}</div>
  return (
    <dialog key={next.id} ref={show} className="bw-praised" aria-labelledby="bw-praised" onCancel={(event) => { event.preventDefault(); close() }}>
      <Cheer stars={24} />
      {words}
    </dialog>
  )
}
