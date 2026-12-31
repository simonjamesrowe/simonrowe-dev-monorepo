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
  // Until a photo has been read, so that what it says is never lost on the way to the right child.
  const [reading, setReading] = useState(false)
  const { child, tabs } = useChildTabs(family.children, reading)
  return (
    <>
      <div className="bw-row"><h1 className="bw-h1 bw-grow">Scan this week’s words</h1>{tabs}</div>
      <p className="bw-lead">
        {!family.owned ? `${child.nickname}’s new words are due by ${dayName(child.scanDay)}.` : family.owned.reminderEmail ? `We’ll email you on ${dayName(child.scanDay)} evening if ${child.nickname}’s week hasn’t been scanned.` : 'Add an email address in Settings to be reminded each week.'}
      </p>
      {/* Keyed, so words read for one child can never be added to the other. */}
      <Week key={child.id} child={child} voiceReady={family.voiceReady} onReading={setReading} />
    </>
  )
}

/** A word in the form. `at` is its place on the page, so that asking about a few keeps the order. */
interface Row extends ReadWord { at: number }

function Week({ child, voiceReady, onReading }: { child: FamilyChild; voiceReady: boolean; onReading: (reading: boolean) => void }) {
  const api = useFamilyApi()
  /** The words being typed or put right, or null when there is nothing to ask. */
  const [words, setWords] = useState<Row[] | null>(null)
  /** Words from the photo that needed no question. They go in with whatever is in the form. */
  const [settled, setSettled] = useState<Row[]>([])
  const [added, setAdded] = useState('')
  const input = useRef<HTMLInputElement>(null)
  const rows = useRef<HTMLUListElement>(null)
  const add = useFamilyChange((family, list: string[]) => family.addWords(child.id, list))
  const together = (asked: Row[]) => [...settled, ...asked].sort((one, other) => one.at - other.at)
    .map((word) => word.text.trim()).filter(Boolean)
  const give = (list: string[], done: () => void) => add.mutate(list, {
    onSuccess: () => {
      setAdded(`Added ${plural(list.length, 'word')} for ${child.nickname}.`)
      done()
    },
  })
  const open = (asked: Row[] | null, sure: Row[] = []) => {
    add.reset()
    setAdded('')
    setSettled(sure)
    setWords(asked)
  }
  const scan = useMutation({
    onMutate: () => onReading(true),
    onSettled: () => onReading(false),
    mutationFn: async (file: File) => {
      const url = URL.createObjectURL(file)
      try {
        return await api.scan(await prepareSchoolNoteImage(url))
      } finally {
        URL.revokeObjectURL(url)
      }
    },
    onSuccess: (read) => {
      if (!read.length) return
      const found = read.map((word, at) => ({ ...word, at }))
      const sure = found.filter((word) => !word.check)
      const unsure = found.filter((word) => word.check)
      open(unsure.length ? unsure : null, sure)
      // The clear ones go straight in. If that fails they are put in the form, so nothing is lost.
      if (sure.length) {
        add.mutate(sure.map((word) => word.text), {
          onSuccess: () => setAdded(`Added ${plural(sure.length, 'word')} for ${child.nickname}.`),
          onError: () => { setSettled([]); setWords(found) },
        })
      }
    },
  })
  const count = words?.length ?? 0
  const before = useRef(0)
  useEffect(() => {
    // Typing them in: Enter makes a new row, so put the cursor in it.
    if (before.current > 0 && count === before.current + 1) rows.current?.querySelector<HTMLInputElement>('li:last-child input')?.focus()
    before.current = count
  }, [count])

  const change = (index: number, text: string) => setWords((held) => held!.map((word, each) => each === index ? { ...word, text, check: false } : word))
  const blank = (): Row => ({ text: '', check: false, at: Number.MAX_SAFE_INTEGER })
  const another = () => setWords((held) => [...(held ?? []), blank()])
  const asking = settled.length > 0
  const all = words ? together(words) : []

  const from = words === null
    ? (
      <section className="bw-panel">
        <h2 className="bw-h2">From the spelling book</h2>
        <p className="bw-soft">The words go straight to {child.nickname}. You’re only asked about any that can’t be read for certain. The photo isn’t kept.</p>
        <input
          ref={input} type="file" accept="image/*" hidden aria-label="Photo of the spelling book"
          onChange={(event) => {
            const file = event.target.files?.[0]
            event.target.value = ''
            setAdded('')
            add.reset()
            if (file) scan.mutate(file)
          }}
        />
        <div className="bw-row">
          <button type="button" className="bw-btn" disabled={scan.isPending} onClick={() => input.current?.click()}>{scan.isPending ? 'Reading the photo…' : 'Take or choose a photo'}</button>
          <button type="button" className="bw-btn bw-btn--line" disabled={scan.isPending} onClick={() => { scan.reset(); open([blank()]) }}>Type them in</button>
        </div>
        {scan.error && <Problem error={scan.error} />}
        {add.isPending && <p role="status">Adding…</p>}
        {scan.data?.length === 0 && <p role="alert">No spelling words could be read in that photo. Try again closer, in good light, with the whole list in the picture. Or type them in.</p>}
        <p role="status">{added}</p>
      </section>
    )
    : (
      <section className="bw-panel">
        <h2 className="bw-h2">{asking ? `Just ${plural(words.length, 'word')} to check` : `${child.nickname}’s words this week`}</h2>
        <p className="bw-soft">{asking ? `The rest were clear, so they’re in. Look in the book for ${words.length === 1 ? 'this one' : 'these'}.` : 'These replace the words there now.'}</p>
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
          <button type="button" className="bw-btn" disabled={all.length === 0 || add.isPending} onClick={() => give(all, () => { setWords(null); setSettled([]) })}>
            {add.isPending ? 'Adding…' : `Give ${child.nickname} ${plural(all.length, 'word')}`}
          </button>
          <button type="button" className="bw-btn bw-btn--line" onClick={() => { scan.reset(); add.reset(); setSettled([]); setWords(null) }}>{asking ? `Leave ${words.length === 1 ? 'this' : 'these'} out` : 'Cancel'}</button>
        </div>
      </section>
    )
  return (
    <div className="bw-cols">
      {from}
      <Current child={child} voiceReady={voiceReady} onChange={() => { scan.reset(); open(child.words.map((word, at) => ({ text: word.text, check: false, at }))) }} />
    </div>
  )
}

function Current({ child, voiceReady, onChange }: { child: FamilyChild; voiceReady: boolean; onChange: () => void }) {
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
            <button type="button" className="bw-btn bw-btn--line" onClick={onChange}>Change these words</button>
          </>
        )}
    </section>
  )
}
