import { useEffect, useRef } from 'react'

import type { StoryQuestion } from '../types'

/** Where a question about a story is answered. A sentence is chosen in the story itself, and `shown` is what was chosen. */
export function StoryAnswerBox({ question: { ask, choices }, verse, typed, shown, onType }: {
  question: StoryQuestion; verse: boolean; typed: string; shown: string | null; onType: (typed: string) => void
}) {
  const first = useRef<HTMLInputElement>(null)
  // Without scrolling, which would lose their place in the story.
  useEffect(() => { first.current?.focus({ preventScroll: true }) }, [])
  return (
    <>
      {ask === 'CHOICE' && (
        <fieldset className="bw-choices bw-choices--text">
          <legend className="bw-hidden">Choose your answer</legend>
          {choices.map((choice, index) => (
            <label key={choice}>
              <input ref={index === 0 ? first : undefined} type="radio" name="answer" value={choice} checked={typed === choice} onChange={() => onType(choice)} />
              <span>{choice}</span>
            </label>
          ))}
        </fieldset>
      )}
      {ask === 'WORD' && (
        <div className="bw-answer bw-answer--word">
          <input
            ref={first} aria-label="Your word" value={typed} onChange={(event) => onType(event.target.value)}
            autoComplete="off" autoCorrect="off" autoCapitalize="none" spellCheck={false} maxLength={40}
          />
        </div>
      )}
      {ask === 'SENTENCE' && (
        <p className={`bw-chosen ${shown ? 'bw-chosen--in' : ''}`} aria-live="polite">
          {shown ?? `Click on the ${verse ? 'line of the poem' : 'sentence in the story'}.`}
        </p>
      )}
    </>
  )
}
