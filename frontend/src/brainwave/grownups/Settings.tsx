import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'

import { MASCOTS, PICTURE_COUNT, PICTURES } from '../pictures'
import { laptopToken, setChildToken, setLaptopToken } from '../session'
import type { ChildDetails, Family, FamilyChild, Weekday } from '../types'
import { Mascot, Problem } from '../ui'
import { shortDay, useFamilyApi, useFamilyChange } from './family'

const DAYS: Weekday[] = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']

export function Settings({ family, onSignOut }: { family: Family; onSignOut: () => void }) {
  const [editing, setEditing] = useState<string | null>(family.children.length ? null : 'new')
  return (
    <>
      <h1 className="bw-h1">Settings</h1>
      <div className="bw-cols">
        <section className="bw-panel">
          <h2 className="bw-h2">Children</h2>
          <ul className="bw-check">
            {family.children.map((child) => (
              <li key={child.id}>
                {editing === child.id ? <ChildForm child={child} onDone={() => setEditing(null)} /> : (
                  <div className="bw-row">
                    <span className="bw-face"><Mascot name={child.mascot} /></span>
                    <span className="bw-grow"><b>{child.nickname}</b><br /><span className="bw-soft">Year {child.year}</span></span>
                    <button type="button" className="bw-btn bw-btn--line" aria-label={`Change ${child.nickname}`} onClick={() => setEditing(child.id)}>Change</button>
                  </div>
                )}
              </li>
            ))}
          </ul>
          {editing === 'new'
            ? <ChildForm onDone={() => setEditing(null)} />
            : <button type="button" className="bw-btn" onClick={() => setEditing('new')}>Add a child</button>}
        </section>
        <div className="bw-stack">
          <Laptops family={family} onSignOut={onSignOut} />
          <Reminder family={family} />
          <section className="bw-panel">
            <h2 className="bw-h2">Voice</h2>
            <p className="bw-soft">
              {family.voiceReady
                ? `${family.voiceCharacters.toLocaleString('en-GB')} of ${family.voiceLimit.toLocaleString('en-GB')} letters recorded this month. When they run out, recording waits for next month and words already recorded carry on.`
                : 'Not switched on. Words are shown on screen, then covered, instead of being said.'}
            </p>
          </section>
        </div>
      </div>
      <button type="button" className="bw-btn bw-btn--line" onClick={onSignOut}>Sign out</button>
    </>
  )
}

function ChildForm({ child, onDone }: { child?: FamilyChild; onDone: () => void }) {
  const [details, setDetails] = useState<ChildDetails>({
    nickname: child?.nickname ?? '', mascot: child?.mascot ?? MASCOTS[0], year: child?.year ?? 3,
    scanDay: child?.scanDay ?? 'FRIDAY', pictures: [],
  })
  const [removing, setRemoving] = useState(false)
  const set = (change: Partial<ChildDetails>) => setDetails((held) => ({ ...held, ...change }))
  const save = useFamilyChange((api, input: ChildDetails) => child ? api.changeChild(child.id, input) : api.addChild(input), onDone)
  const remove = useFamilyChange((api, id: string) => api.removeChild(id), onDone)
  const { pictures } = details
  const ready = details.nickname.trim() !== '' && (pictures.length === PICTURE_COUNT || (child !== undefined && pictures.length === 0))
  return (
    <form className="bw-form" onSubmit={(event) => { event.preventDefault(); if (ready) save.mutate(details) }}>
      <label className="bw-field">Nickname. Not their full name
        <input value={details.nickname} maxLength={20} autoComplete="off" onChange={(event) => set({ nickname: event.target.value })} />
      </label>
      <div className="bw-row">
        <label className="bw-field">School year
          <select
            value={details.year}
            onChange={(event) => {
              const year = Number(event.target.value)
              // The school gives Year 6 its words on Monday and the others theirs by Friday.
              set(child ? { year } : { year, scanDay: year === 6 ? 'MONDAY' : 'FRIDAY' })
            }}
          >
            {[3, 4, 5, 6].map((year) => <option key={year} value={year}>Year {year}</option>)}
          </select>
        </label>
        <label className="bw-field">New words are scanned by
          <select value={details.scanDay} onChange={(event) => set({ scanDay: event.target.value as Weekday })}>
            {DAYS.map((day) => <option key={day} value={day}>{day[0] + day.slice(1).toLowerCase()}</option>)}
          </select>
        </label>
      </div>
      <fieldset className="bw-faces">
        <legend>Animal</legend>
        {MASCOTS.map((mascot) => (
          <button key={mascot} type="button" aria-label={mascot} aria-pressed={details.mascot === mascot} onClick={() => set({ mascot })}><Mascot name={mascot} /></button>
        ))}
      </fieldset>
      <fieldset>
        <legend>
          Three secret pictures, in order{child && '. Leave these alone to keep the ones they have'}
        </legend>
        <p className="bw-form__picked" role="status">
          {pictures.length ? `Picked: ${pictures.map((name) => PICTURES.find(([known]) => known === name)![1]).join(' ')}` : 'None picked'}
          {pictures.length > 0 && <button type="button" className="bw-link" onClick={() => set({ pictures: [] })}>Clear</button>}
        </p>
        <div className="bw-pin bw-pin--small">
          {PICTURES.map(([name, picture]) => (
            <button key={name} type="button" aria-label={name} disabled={pictures.length === PICTURE_COUNT} onClick={() => set({ pictures: [...pictures, name] })}>{picture}</button>
          ))}
        </div>
      </fieldset>
      {(save.error ?? remove.error) && <Problem error={(save.error ?? remove.error)!} />}
      <div className="bw-row">
        <button type="submit" className="bw-btn" disabled={!ready || save.isPending}>{child ? 'Save' : 'Add child'}</button>
        <button type="button" className="bw-btn bw-btn--line" onClick={onDone}>Cancel</button>
        {child && !removing && <button type="button" className="bw-link" onClick={() => setRemoving(true)}>Remove {child.nickname}</button>}
      </div>
      {child && removing && (
        <div className="bw-note bw-note--try" role="alert">
          <p>This deletes {child.nickname}’s stickers, points and answers for good. Copies stay in the nightly backups for about a week.</p>
          <div className="bw-row">
            <button type="button" className="bw-btn" disabled={remove.isPending} onClick={() => remove.mutate(child.id)}>Yes, remove {child.nickname}</button>
            <button type="button" className="bw-btn bw-btn--line" onClick={() => setRemoving(false)}>Keep</button>
          </div>
        </div>
      )}
    </form>
  )
}

function Laptops({ family, onSignOut }: { family: Family; onSignOut: () => void }) {
  const api = useFamilyApi()
  const [label, setLabel] = useState('')
  const add = useMutation({
    mutationFn: () => api.addDevice(label),
    onSuccess: ({ token }) => {
      setLaptopToken(token)
      setChildToken(null)
      // A child is about to use this laptop, so the grown-ups' pages must need signing in to again.
      onSignOut()
    },
  })
  const remove = useFamilyChange((family, id: string) => family.removeDevice(id))
  return (
    <section className="bw-panel">
      <h2 className="bw-h2">Laptops</h2>
      <ul className="bw-check">
        {family.devices.map((device) => (
          <li key={device.id} className="bw-row">
            <span className="bw-grow"><b>{device.label}</b><br /><span className="bw-soft">Set up {shortDay(device.addedOn)}</span></span>
            <button type="button" className="bw-btn bw-btn--line" aria-label={`Remove ${device.label}`} disabled={remove.isPending} onClick={() => remove.mutate(device.id)}>Remove</button>
          </li>
        ))}
      </ul>
      {remove.error && <Problem error={remove.error} />}
      <form className="bw-form" onSubmit={(event) => { event.preventDefault(); add.mutate() }}>
        <label className="bw-field">{laptopToken() ? 'This laptop is set up. Set it up again as' : 'Set up the laptop you’re using now. Give it a name'}
          <input value={label} maxLength={40} placeholder="Kitchen laptop" onChange={(event) => setLabel(event.target.value)} />
        </label>
        <p className="bw-soft">This signs you out here, so the children can’t open these pages. They can then play on it for a year.</p>
        <button type="submit" className="bw-btn" disabled={!label.trim() || add.isPending}>Set up this laptop</button>
      </form>
      {add.error && <Problem error={add.error} />}
    </section>
  )
}

function Reminder({ family }: { family: Family }) {
  const [email, setEmail] = useState(family.reminderEmail ?? '')
  const save = useFamilyChange((api, address: string) => api.setReminder(address))
  return (
    <section className="bw-panel">
      <h2 className="bw-h2">Weekly reminder</h2>
      <form className="bw-form" onSubmit={(event) => { event.preventDefault(); save.mutate(email) }}>
        <label className="bw-field">Email if a week hasn’t been scanned
          <input type="email" value={email} onChange={(event) => setEmail(event.target.value)} />
        </label>
        <div className="bw-row"><button type="submit" className="bw-btn" disabled={save.isPending}>Save</button><span role="status">{save.isSuccess && (family.reminderEmail ? 'Saved.' : 'Reminders are off.')}</span></div>
      </form>
      {save.error && <Problem error={save.error} />}
    </section>
  )
}
