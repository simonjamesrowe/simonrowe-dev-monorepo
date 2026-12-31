import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'

import { Guide } from '../Guide'
import type { Family } from '../types'
import { Problem } from '../ui'
import { useFamilyApi } from './family'

export function HelpPage({ family }: { family: Family }) {
  return (
    <div className="bw-guide">
      <h1 className="bw-h1">Help</h1>
      {!family.owned && <Tell />}
      <Guide />
    </div>
  )
}

/** What a helper thinks of the game. It is emailed to the owner, and kept in their Settings. */
function Tell() {
  const api = useFamilyApi()
  const [text, setText] = useState('')
  const send = useMutation({ mutationFn: () => api.sendFeedback(text), onSuccess: () => setText('') })
  return (
    <section className="bw-panel">
      <form className="bw-form" onSubmit={(event) => { event.preventDefault(); send.mutate() }}>
        <h2 className="bw-h2">What do you think?</h2>
        <label className="bw-field">What works, what doesn’t, and what’s missing
          <textarea value={text} rows={4} maxLength={2000} onChange={(event) => setText(event.target.value)} />
        </label>
        <div className="bw-row">
          <button type="submit" className="bw-btn" disabled={!text.trim() || send.isPending}>Send</button>
          <span role="status">{send.isSuccess && !text && 'Sent. Thank you.'}</span>
        </div>
        {send.error && <Problem error={send.error} />}
      </form>
    </section>
  )
}
