import { useEffect, useRef, useState } from 'react'
import { useMutation } from '@tanstack/react-query'

import { prepareSchoolNoteImage } from '../../pages/admin/schoolNoteImage'
import { useClips } from '../player'
import { plural } from '../text'
import type { Family, FamilyChild, ReadWord, Weekday } from '../types'
import { Problem } from '../ui'
import { shortDay, useChildTabs, useFamilyApi, useFamilyChange } from './family'

const dayName = (day: Weekday) => day[0] + day.slice(1).toLowerCase()

export function ScanWords({ family }: { family: Family }) {
  const { child, tabs } = useChildTabs(family.children)
  return (
    <>
      <div className="bw-row"><h1 className="bw-h1 bw-grow">Scan this week’s words</h1>{tabs}</div>
      <p className="bw-lead">
        {family.reminderEmail ? `We’ll email you on ${dayName(child.scanDay)} evening if ${child.nickname}’s week hasn’t been scanned.` : 'Add an email address in Settings to be reminded each week.'}
      </p>
      {/* Keyed, so words read for one child can never be added to the other. */}
      <div className="bw-cols" key={child.id}><NewWords child={child} /><Current child={child} voiceReady={family.voiceReady} /></div>
    </>
  )
}

function NewWords({ child }: { child: FamilyChild }) {
  const api = useFamilyApi()
  const [words, setWords] = useState<ReadWord[] | null>(null)
  const [added, setAdded] = useState('')
  const input = useRef<HTMLInputElement>(null)
  const rows = useRef<HTMLUListElement>(null)
  const scan = useMutation({
    mutationFn: async (file: File) => {
      const url = URL.createObjectURL(file)
      try {
        return await api.scan(await prepareSchoolNoteImage(url))
      } finally {
        URL.revokeObjectURL(url)
      }
    },
    onSuccess: (read) => { if (read.length) setWords(read) },
  })
  const filled = (words ?? []).map((word) => word.text.trim()).filter(Boolean)
  const add = useFamilyChange((family, list: string[]) => family.addWords(child.id, list), () => {
    setAdded(`Added ${plural(filled.length, 'word')} for ${child.nickname}.`)
    setWords(null)
  })
  const count = words?.length ?? 0
  const before = useRef(0)
  useEffect(() => {
    // Typing them in: Enter makes a new row, so put the cursor in it.
    if (before.current > 0 && count === before.current + 1) rows.current?.querySelector<HTMLInputElement>('li:last-child input')?.focus()
    before.current = count
  }, [count])

  const change = (index: number, text: string) => setWords((held) => held!.map((word, at) => at === index ? { text, check: false } : word))
  const another = () => setWords((held) => [...(held ?? []), { text: '', check: false }])

  if (!words) {
    return (
      <section className="bw-panel">
        <h2 className="bw-h2">From the spelling book</h2>
        <p className="bw-soft">The photo is read once and not kept. You check the words before {child.nickname} sees them.</p>
        <input
          ref={input} type="file" accept="image/*" hidden aria-label="Photo of the spelling book"
          onChange={(event) => {
            const file = event.target.files?.[0]
            event.target.value = ''
            setAdded('')
            if (file) scan.mutate(file)
          }}
        />
        <div className="bw-row">
          <button type="button" className="bw-btn" disabled={scan.isPending} onClick={() => input.current?.click()}>{scan.isPending ? 'Reading the photo…' : 'Take or choose a photo'}</button>
          <button type="button" className="bw-btn bw-btn--line" disabled={scan.isPending} onClick={() => { setAdded(''); scan.reset(); another() }}>Type them in</button>
        </div>
        {scan.error && <Problem error={scan.error} />}
        {scan.data?.length === 0 && <p role="alert">No spelling words could be read in that photo. Try again closer, in good light, with the whole list in the picture. Or type them in.</p>}
        <p role="status">{added}</p>
      </section>
    )
  }
  return (
    <section className="bw-panel">
      <h2 className="bw-h2">Are these right?</h2>
      <p className="bw-soft">Check each one against the book. These replace {child.nickname}’s words for this week.</p>
      <form onSubmit={(event) => { event.preventDefault(); if (words[words.length - 1].text.trim()) another() }}>
        <ul className="bw-words" ref={rows}>
          {words.map((word, index) => (
            <li key={index}>
              <input
                aria-label={`Word ${index + 1}`} value={word.text} maxLength={30} autoCapitalize="none" autoCorrect="off" spellCheck={false}
                className={word.check ? 'bw-words__check' : ''} onChange={(event) => change(index, event.target.value)}
              />
              <button type="button" className="bw-link" aria-label={`Remove word ${index + 1}`} onClick={() => setWords(words.filter((_, at) => at !== index))}>Remove</button>
              {word.check && <span className="bw-soft">Not sure about this one. Is it right?</span>}
            </li>
          ))}
        </ul>
        <button type="submit" className="bw-btn bw-btn--line">Add another word</button>
      </form>
      {add.error && <Problem error={add.error} />}
      <div className="bw-row">
        <button type="button" className="bw-btn" disabled={filled.length === 0 || add.isPending} onClick={() => add.mutate(filled)}>
          {add.isPending ? 'Adding…' : `Give ${child.nickname} ${plural(filled.length, 'word')}`}
        </button>
        <button type="button" className="bw-btn bw-btn--line" onClick={() => { scan.reset(); setWords(null) }}>Start again</button>
      </div>
    </section>
  )
}

function Current({ child, voiceReady }: { child: FamilyChild; voiceReady: boolean }) {
  const play = useClips(useFamilyApi().clip)
  return (
    <section className="bw-panel">
      <h2 className="bw-h2">{child.nickname}’s words now</h2>
      {child.words.length === 0
        ? <p className="bw-soft">None yet. {child.nickname} still has the school’s word list and extra words to play.</p>
        : (
          <>
            <p className="bw-soft">Added {shortDay(child.wordsAddedOn!)}. {voiceReady ? 'Recordings take a minute or two.' : 'The voice isn’t switched on, so words are shown on screen.'}</p>
            <table className="bw-table">
              <tbody>
                {child.words.map((word) => (
                  <tr key={word.id}>
                    <td><b>{word.text}</b><br /><span className="bw-soft">{word.sentence}</span></td>
                    <td>{word.clip && <button type="button" className="bw-chip" aria-label={`Hear ${word.text}`} onClick={() => { play(word.clip!).catch(() => undefined) }}>Hear it</button>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </>
        )}
    </section>
  )
}
