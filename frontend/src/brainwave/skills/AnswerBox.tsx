import { useEffect, useRef } from 'react'

import type { SkillQuestion } from '../types'
import { picked } from './answers'
import { MathsText, TypedFraction } from './Written'

/** A sentence being asked about, with the word in square brackets underlined. */
export function Passage({ text }: { text: string }) {
  return <p className="bw-passage">{text.split(/\[([^\]]+)\]/).map((part, index) => index % 2 ? <u key={index}>{part}</u> : part)}</p>
}

/** Where a maths or grammar question is answered, whatever kind it is. */
export function AnswerBox({ question, typed, onType }: { question: SkillQuestion; typed: string; onType: (typed: string) => void }) {
  const first = useRef<HTMLElement>(null)
  useEffect(() => {
    const box = first.current
    box?.focus()
    // Not selected all at once, or the first key would wipe out the sentence they are to put right.
    if (box instanceof HTMLTextAreaElement) box.setSelectionRange(box.value.length, box.value.length)
  }, [])
  const { ask, choices, before, after, passage, picks } = question
  const input = (node: HTMLInputElement | null) => { first.current = node }

  if (ask === 'CHOICE') {
    return (
      <fieldset className={`bw-choices ${choices.some((choice) => choice.length > 24) ? 'bw-choices--text' : ''}`}>
        <legend className="bw-hidden">Choose your answer</legend>
        {choices.map((choice, index) => (
          <label key={choice}>
            <input ref={index === 0 ? input : undefined} type="radio" name="answer" value={choice} checked={typed === choice} onChange={() => onType(choice)} />
            <span><MathsText text={choice} /></span>
          </label>
        ))}
      </fieldset>
    )
  }
  if (ask === 'PICK') {
    const chosen = picked(typed)
    const pick = (place: number) => {
      const others = chosen.filter((each) => each !== place)
      // With one to find, another click moves the choice. With more, each click adds one until there are enough.
      if (others.length === chosen.length && picks > 1 && chosen.length >= picks) return
      const next = others.length < chosen.length ? others : picks === 1 ? [place] : [...others, place]
      onType(next.sort((a, b) => a - b).join(','))
    }
    return (
      <div className="bw-centre">
        <div className="bw-pick" role="group" aria-label="The sentence. Click on your answer">
          {(passage ?? '').split(' ').map((word, place) => (
            <button
              key={place} ref={place === 0 ? (node) => { first.current = node } : undefined} type="button"
              aria-pressed={chosen.includes(place)} onClick={() => pick(place)}
            >{word}</button>
          ))}
        </div>
        {picks > 1 && <p className="bw-soft" aria-live="polite">{chosen.length} of {picks} words chosen</p>}
      </div>
    )
  }
  if (ask === 'FIX') {
    return (
      <label className="bw-fix">
        <span className="bw-soft">Click into the sentence and put it right</span>
        <textarea
          ref={(node) => { first.current = node }} value={typed} rows={2} maxLength={400} autoComplete="off" autoCorrect="off" autoCapitalize="none"
          spellCheck={false} onChange={(event) => onType(event.target.value.replace(/\n/g, ' '))}
          onKeyDown={(event) => {
            if (event.key !== 'Enter' || event.repeat) return
            event.preventDefault()
            event.currentTarget.form?.requestSubmit()
          }}
        />
      </label>
    )
  }
  return (
    <>
      <div className={`bw-answer ${ask === 'WORD' ? 'bw-answer--word' : ''}`}>
        {before && <span aria-hidden="true">{before}</span>}
        <input
          ref={input} aria-label={after ? `Your answer, in ${after}` : 'Your answer'} value={typed} onChange={(event) => onType(event.target.value)}
          inputMode={ask === 'NUMBER' ? 'decimal' : 'text'} autoComplete="off" autoCorrect="off" autoCapitalize="none" spellCheck={false} maxLength={ask === 'WORD' ? 60 : 20}
        />
        {after && <span aria-hidden="true">{after}</span>}
      </div>
      {ask === 'FRACTION' && (typed.includes('/')
        ? <TypedFraction typed={typed} />
        : <p className="bw-keys">Type three quarters as <kbd>3/4</kbd> and one and a half as <kbd>1 1/2</kbd></p>)}
    </>
  )
}
