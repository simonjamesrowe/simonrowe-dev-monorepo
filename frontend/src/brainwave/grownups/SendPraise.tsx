import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import type { FamilyChild } from '../types'
import { Problem } from '../ui'
import { shortDay, useFamilyApi } from './family'

const SIGNED = 'brainwave.signed'

/** Tells a child well done. It pops up on their screen, straight away if they are playing. */
export function SendPraise({ child }: { child: FamilyChild }) {
  const api = useFamilyApi()
  const client = useQueryClient()
  const [open, setOpen] = useState(false)
  const [text, setText] = useState('')
  const [signed, setSigned] = useState(() => localStorage.getItem(SIGNED) ?? '')
  const key = ['praise', child.id]
  const sent = useQuery({ queryKey: key, queryFn: () => api.praise(child.id) })
  const send = useMutation({
    mutationFn: () => api.sendPraise(child.id, text, signed),
    onSuccess: (now) => {
      localStorage.setItem(SIGNED, signed)
      client.setQueryData(key, now)
      setText('')
    },
  })
  const picks = [`Well done, ${child.nickname}!`, 'I’m so proud of you!', 'Brilliant work this week!', 'Keep going!']
  return (
    <section className="bw-panel bw-praise">
      <div className="bw-row">
        <h2 className="bw-h2 bw-grow">Tell {child.nickname} well done</h2>
        {!open && <button type="button" className="bw-btn" onClick={() => setOpen(true)}>Write a message</button>}
      </div>
      {open && (
        <form className="bw-form" onSubmit={(event) => { event.preventDefault(); send.mutate() }}>
          <div className="bw-tabs bw-praise__picks">
            {picks.map((pick) => <button key={pick} type="button" aria-pressed={text === pick} onClick={() => setText(pick)}>{pick}</button>)}
          </div>
          <label className="bw-field">Your message
            <textarea value={text} rows={2} maxLength={140} onChange={(event) => setText(event.target.value)} />
          </label>
          <label className="bw-field">Sign it as {child.nickname} knows you
            <input value={signed} maxLength={40} placeholder="Grandma" onChange={(event) => setSigned(event.target.value)} />
          </label>
          <div className="bw-row">
            <button type="submit" className="bw-btn" disabled={!text.trim() || !signed.trim() || send.isPending}>Send</button>
            <button type="button" className="bw-btn bw-btn--line" onClick={() => setOpen(false)}>Close</button>
            <span role="status">{send.isSuccess && !text && `Sent. ${child.nickname} will see it as soon as they’re playing.`}</span>
          </div>
          {send.error && <Problem error={send.error} />}
        </form>
      )}
      {sent.data && sent.data.length > 0 && (
        <ul className="bw-praise__sent">
          {sent.data.map((each, index) => (
            <li key={index}>“{each.text}” from {each.signed}. <span className="bw-soft">{each.seenOn ? `Seen ${shortDay(each.seenOn)}` : 'Not seen yet'}</span></li>
          ))}
        </ul>
      )}
    </section>
  )
}
