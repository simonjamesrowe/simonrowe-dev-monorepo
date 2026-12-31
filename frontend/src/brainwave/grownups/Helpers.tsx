import { useState } from 'react'

import type { Family } from '../types'
import { Problem } from '../ui'
import { shortDay, useCoparent, useFamilyChange } from './family'

type Owned = NonNullable<Family['owned']>

/** The other grown-ups, for the owner only. They are in from the moment they are added. */
export function Helpers({ owned }: { owned: Owned }) {
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [from, setFrom] = useState(owned.name ?? '')
  const [removing, setRemoving] = useState<string | null>(null)
  const add = useFamilyChange((api, helper: { name: string; email: string; from: string }) => api.addHelper(helper), () => {
    setName('')
    setEmail('')
  })
  const send = useFamilyChange((api, id: string) => api.emailHelper(id))
  const remove = useFamilyChange((api, id: string) => api.removeHelper(id), () => setRemoving(null))
  const people = (useCoparent().data?.people ?? []).filter((person) => !owned.helpers.some((helper) => helper.email === person.email))
  const write = (typed: string) => {
    setEmail(typed)
    const person = people.find((each) => each.email === typed)
    // Their first name, because the email to them starts with it.
    if (person && !name.trim()) setName(person.name.trim().split(/\s+/)[0])
  }
  const failed = add.error ?? send.error ?? remove.error
  return (
    <section className="bw-panel">
      <h2 className="bw-h2">Other grown-ups</h2>
      <p className="bw-soft">They can do everything here except add or remove a child, let in other grown-ups, change your reminder or download the data.</p>
      <ul className="bw-check">
        {owned.helpers.map((helper) => (
          <li key={helper.id}>
            <div className="bw-row">
              <span className="bw-grow bw-helper">
                <b>{helper.name}</b><br />{helper.email}<br />
                <span className="bw-soft">{helper.emailedOn ? `Emailed ${shortDay(helper.emailedOn)}` : 'The email wasn’t sent'}. {helper.seenOn ? `Last here ${shortDay(helper.seenOn)}` : 'Hasn’t signed in yet'}.</span>
              </span>
              {removing !== helper.id && (
                <>
                  <button type="button" className="bw-btn bw-btn--line" disabled={send.isPending} aria-label={`Email ${helper.name} again`} onClick={() => send.mutate(helper.id)}>Email again</button>
                  <button type="button" className="bw-link" aria-label={`Remove ${helper.name}`} onClick={() => setRemoving(helper.id)}>Remove</button>
                </>
              )}
            </div>
            {removing === helper.id && (
              <div className="bw-note bw-note--try" role="alert">
                <p>{helper.name} won’t be able to open these pages any more. If they set up a laptop, remove that too.</p>
                <div className="bw-row">
                  <button type="button" className="bw-btn" disabled={remove.isPending} onClick={() => remove.mutate(helper.id)}>Yes, remove {helper.name}</button>
                  <button type="button" className="bw-btn bw-btn--line" onClick={() => setRemoving(null)}>Keep</button>
                </div>
              </div>
            )}
          </li>
        ))}
      </ul>
      <form className="bw-form" onSubmit={(event) => { event.preventDefault(); add.mutate({ name, email, from }) }}>
        <label className="bw-field">The email address they use for CoParent
          <input type="email" value={email} autoComplete="off" list="bw-coparent-people" onChange={(event) => write(event.target.value)} />
        </label>
        <datalist id="bw-coparent-people">
          {people.map((person) => <option key={person.email} value={person.email}>{person.name}</option>)}
        </datalist>
        <label className="bw-field">Their name
          <input value={name} maxLength={40} autoComplete="off" onChange={(event) => setName(event.target.value)} />
        </label>
        <label className="bw-field">Your name, to sign the email
          <input value={from} maxLength={40} autoComplete="given-name" onChange={(event) => setFrom(event.target.value)} />
        </label>
        <p className="bw-soft">They get an email saying what this is and how to start. There’s nothing for them to accept.</p>
        <button type="submit" className="bw-btn" disabled={!name.trim() || !email.trim() || !from.trim() || add.isPending}>Add and email them</button>
      </form>
      {failed && <Problem error={failed} />}
    </section>
  )
}

export function Feedback({ said }: { said: Owned['feedback'] }) {
  if (said.length === 0) return null
  return (
    <section className="bw-panel">
      <h2 className="bw-h2">What they think</h2>
      <ul className="bw-check">
        {said.map((each, index) => (
          <li key={index}><p className="bw-said">{each.text}</p><p className="bw-soft">{each.name}, {shortDay(each.day)}</p></li>
        ))}
      </ul>
    </section>
  )
}
