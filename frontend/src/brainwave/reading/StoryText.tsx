import { useEffect, useRef, type KeyboardEvent } from 'react'

import type { StoryText as Text } from '../types'

const reducedMotion = () => window.matchMedia?.('(prefers-reduced-motion: reduce)').matches

/** Only where the story is beside the question. Stacked, moving the story would hide the question. */
const besideQuestion = () => window.matchMedia?.('(min-width: 961px)').matches

/**
 * A story, with its paragraphs numbered as they are in the SATs reading paper. Sentences are
 * separate, so that one can be chosen as an answer, marked as the reason for one, or followed as
 * it is read aloud.
 */
export function StoryText({ story, saying = null, evidence = [], look = [], picking, onHear }: {
  story: Pick<Text, 'paragraphs' | 'verse'>
  /** The sentence being read aloud. */
  saying?: number | null
  /** Sentences that show the answer. */
  evidence?: number[]
  /** Paragraphs to read again. */
  look?: number[]
  /** Given while the answer is a sentence. */
  picking?: { chosen: number | null; onPick: (sentence: number) => void; label: string }
  onHear?: (sentence: number) => void
}) {
  const box = useRef<HTMLDivElement>(null)
  const firstEvidence = evidence[0]
  const firstLook = look[0]

  useEffect(() => {
    if (saying === null) return
    show(box.current?.querySelector(`[data-sentence="${saying}"]`), 'nearest')
  }, [saying])
  useEffect(() => {
    if (!besideQuestion()) return
    if (firstEvidence !== undefined) show(box.current?.querySelector(`[data-sentence="${firstEvidence}"]`), 'center')
    else if (firstLook !== undefined) show(box.current?.querySelectorAll('.bw-story__para')[firstLook], 'center')
  }, [firstEvidence, firstLook])

  const count = story.paragraphs.flat().length
  const onKey = (event: KeyboardEvent, sentence: number) => {
    if (!picking) return
    const move = { ArrowDown: 1, ArrowRight: 1, ArrowUp: -1, ArrowLeft: -1 }[event.key]
    if (move === undefined && event.key !== ' ' && event.key !== 'Enter') return
    event.preventDefault()
    const to = (sentence + (move ?? 0) + count) % count
    picking.onPick(to)
    box.current?.querySelector<HTMLElement>(`[data-sentence="${to}"]`)?.focus()
  }

  let first = 0
  return (
    <div
      ref={box} className={`bw-story ${story.verse ? 'bw-story--verse' : ''} ${picking ? 'bw-story--pick' : onHear ? 'bw-story--hear' : ''}`}
      role={picking ? 'radiogroup' : undefined} aria-label={picking?.label}
    >
      {story.paragraphs.map((sentences, paragraph) => {
        const from = first
        first += sentences.length
        return (
          <div key={paragraph} className={`bw-story__para ${look.includes(paragraph) ? 'bw-story__look' : ''}`}>
            <span className="bw-story__number" aria-hidden="true">{paragraph + 1}</span>
            <p>
              {sentences.map((text, index) => {
                const sentence = from + index
                const chosen = picking?.chosen === sentence
                const marks = [saying === sentence && 'bw-story__saying', evidence.includes(sentence) && 'bw-story__evidence', chosen && 'bw-story__chosen']
                const props = picking
                  ? {
                    role: 'radio', 'aria-checked': chosen, tabIndex: sentence === (picking.chosen ?? 0) ? 0 : -1,
                    onClick: () => picking.onPick(sentence), onKeyDown: (event: KeyboardEvent) => onKey(event, sentence),
                  }
                  // A mouse's way to start from here. The button that reads the story is the keyboard's.
                  : onHear ? { onClick: () => onHear(sentence) } : {}
                return <span key={sentence}><span data-sentence={sentence} className={marks.filter(Boolean).join(' ')} {...props}>{text}</span>{' '}</span>
              })}
            </p>
          </div>
        )
      })}
    </div>
  )
}

function show(found: Element | null | undefined, block: ScrollLogicalPosition) {
  found?.scrollIntoView?.({ block, behavior: reducedMotion() ? 'auto' : 'smooth' })
}
