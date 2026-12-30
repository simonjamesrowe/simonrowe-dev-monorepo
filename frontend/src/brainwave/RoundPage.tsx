import { useCallback, useEffect, useRef, useState, type MouseEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, Navigate } from 'react-router-dom'

import { BrainwaveError } from './api'
import { stopSound, useClips } from './player'
import { ALBUM, HOME, ROUND, useHome, usePlay, useStartRound } from './play'
import { compare, typeKey, type Piece } from './spelling'
import { plural } from './text'
import type { Answered, Home, Question, RoundView, Why } from './types'
import { Loading, Problem, Sticker, Tricky } from './ui'

const REASONS: Record<Why, string> = {
  SCHOOL: 'This week’s school words',
  AGAIN: 'Words to go over again',
  LIST: 'From your year’s word list',
  EXTRA: 'Extra words',
  KEEP: 'Keeping old words sharp',
}

type Result = 'first' | 'second' | 'missed' | 'done'

export function RoundPage() {
  const api = usePlay()
  // Never fetched again by itself: the answers move it on.
  const round = useQuery({ queryKey: ROUND, queryFn: api.current, staleTime: Infinity })
  if (round.error && !round.data) return <Problem error={round.error} onRetry={() => void round.refetch()} />
  if (round.isPending) return <Loading />
  if (!round.data) return <Navigate to="/" replace />
  return <Playing key={round.data.roundId} started={round.data} />
}

/**
 * Holds the round itself, so the word, the result and the box always change together. The cache is
 * told as well, but it reports back a moment later: long enough to say the last word again.
 */
function Playing({ started }: { started: RoundView }) {
  const api = usePlay()
  const client = useQueryClient()
  const play = useClips(api.clip)
  const [round, setRound] = useState(started)
  const [typed, setTyped] = useState('')
  const [answered, setAnswered] = useState<Answered | null>(null)
  const [results, setResults] = useState<Record<number, Result>>({})
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)
  const sending = useRef(false)

  const question = round.question
  const finishedWord = answered !== null && !answered.again && answered.right !== null
  const position = question?.position
  const clip = question?.clip ?? null
  const go = question?.go

  const say = useCallback((fromMs: number) => {
    if (clip) play(clip, fromMs).catch(() => setMessage('The sound didn’t load. Press the button to try again.'))
  }, [clip, play])

  // Says each new word once. A second look at the same word waits to be asked.
  useEffect(() => {
    if (go === 1 && !finishedWord) say(0)
  }, [position, go, finishedWord, say])

  const moveTo = useCallback((next: RoundView | null) => {
    setAnswered(null)
    setTyped('')
    setMessage('')
    if (next) setRound(next)
    client.setQueryData(ROUND, next)
    if (!next?.question) {
      void client.invalidateQueries({ queryKey: HOME })
      void client.invalidateQueries({ queryKey: ALBUM })
    }
  }, [client])

  /** One request at a time, however many times Enter is pressed. */
  const send = async (request: () => Promise<void>) => {
    if (sending.current) return
    sending.current = true
    setBusy(true)
    setMessage('')
    try {
      await request()
    } catch (error) {
      if (error instanceof BrainwaveError && error.status === 409) {
        // The round moved on somewhere else, such as another tab. Show where it is now.
        moveTo(await api.current().catch(() => null))
      } else {
        setMessage(error instanceof BrainwaveError ? error.message : 'That didn’t send. Press Check to try again.')
      }
    } finally {
      sending.current = false
      setBusy(false)
    }
  }

  const check = () => {
    if (!question || !typed.trim()) return
    void send(async () => {
      const answer = await api.answer(round.roundId, question.position, question.go, typed)
      if (answer.right === null) {
        setResults((held) => ({ ...held, [question.position]: 'done' }))
        moveTo(answer.next)
        return
      }
      setTyped('')
      setAnswered(answer)
      if (answer.points) {
        // The total at the top goes up as each word is won. It is fetched afresh when the round ends.
        client.setQueryData<Home>(HOME, (held) => held && { ...held, week: held.week + answer.points, today: held.today + answer.points })
      }
      if (answer.again) {
        setRound(answer.next)
        client.setQueryData(ROUND, answer.next)
      } else {
        const result = !answer.right ? 'missed' : question.go === 1 ? 'first' : 'second'
        setResults((held) => ({ ...held, [question.position]: result }))
      }
    })
  }

  const wrongSound = () => {
    if (!question) return
    stopSound()
    void send(async () => {
      const next = await api.soundedWrong(round.roundId, question.position)
      setResults((held) => ({ ...held, [question.position]: 'done' }))
      moveTo(next)
    })
  }

  const press = (key: string) => {
    if (!question) return
    const next = typeKey(typed, key, question.spaced)
    if (next !== null) setTyped(next)
  }

  // The latest handler, so the listener below is added once and never works from an old answer.
  const onKey = useRef<(event: KeyboardEvent) => void>(() => undefined)
  onKey.current = (event) => {
    if (event.ctrlKey || event.metaKey || event.altKey || !question) return
    const active = document.activeElement
    // A button reached with Tab keeps its own Enter and Space.
    const onButton = active instanceof HTMLElement && active.matches('button, a') && !active.hasAttribute('data-next')
    if (finishedWord) {
      if (event.key === 'Enter' && !onButton) {
        event.preventDefault()
        // Holding Enter to check must not also skip the answer.
        if (!event.repeat) moveTo(answered!.next)
      }
      return
    }
    if (onButton && (event.key === 'Enter' || event.key === ' ')) return
    if (event.key === 'Enter') {
      event.preventDefault()
      if (!event.repeat) check()
      return
    }
    const next = typeKey(typed, event.key, question.spaced)
    if (next !== null) {
      event.preventDefault()
      if (onButton) active.blur()
      setTyped(next)
    } else if (event.key === ' ') {
      event.preventDefault()
      if (!event.repeat) say(0)
    }
  }
  useEffect(() => {
    const listener = (event: KeyboardEvent) => onKey.current(event)
    window.addEventListener('keydown', listener)
    return () => window.removeEventListener('keydown', listener)
  }, [])

  if (!question) return <Finished round={round} />
  const why = question.why ? REASONS[question.why] : 'Practice test'
  // While a finished word is on screen, `round` is still the one it was asked in.
  return (
    <div className="bw-round">
      <p className="bw-round__why"><b>{why}</b> <span className="bw-soft">{question.position + 1} of {round.total}</span></p>
      <div className="bw-progress" role="img" aria-label={`Word ${question.position + 1} of ${round.total}`}>
        {Array.from({ length: round.total }, (_, index) => (
          <i key={index} className={results[index] ? `bw-progress__${results[index]}` : index < question.position ? 'bw-progress__done' : index === question.position ? 'bw-progress__now' : ''} />
        ))}
      </div>
      {finishedWord
        ? <Outcome answered={answered!} go={question.go} onNext={() => moveTo(answered!.next)} />
        : (
          <>
            <Prompt question={question} answered={answered} typed={typed} onSay={say} />
            <div className="bw-write" role="textbox" aria-readonly="true" aria-label="Your spelling" aria-live="polite">{typed}</div>
            <p className="bw-round__message" role="status">{message}</p>
            <div className="bw-row bw-row--middle bw-fine">
              <button type="button" className="bw-btn" disabled={busy || !typed.trim()} onMouseDown={keepFocus} onClick={check}>Check</button>
            </div>
            <p className="bw-keys bw-fine">
              Type the word, then press <kbd>Enter</kbd>.{' '}
              {question.spaced ? 'This one is more than one word, so use the space bar between them.'
                : clip && <>Press <kbd>Space</kbd> to hear it again.</>}
            </p>
            <Letters spaced={question.spaced} busy={busy} onKey={press} onCheck={check} />
            {clip && <button type="button" className="bw-link" disabled={busy} onMouseDown={keepFocus} onClick={wrongSound}>That sounded wrong. Skip this word</button>}
          </>
        )}
      {finishedWord && <span className="bw-hidden" aria-live="polite">{answered!.right ? 'Right' : 'Not right'}</span>}
    </div>
  )
}

/** Pressing a button with the mouse must not take the keyboard away from the word. */
const keepFocus = (event: MouseEvent) => event.preventDefault()

function Prompt({ question, answered, typed, onSay }: {
  question: Question; answered: Answered | null; typed: string; onSay: (fromMs: number) => void
}) {
  const { clip, show, tricky, sentence, wordStartMs, go } = question
  const looked = answered?.again ? answered : null
  return (
    <>
      {looked && (typed === ''
        ? <div className="bw-note bw-note--try"><Compared answered={looked} /><p>Look at the coloured letters. When you start typing, the word hides.</p></div>
        : <p className="bw-covered">Covered up. Delete your letters to look again.</p>)}
      {!looked && go === 2 && <p className="bw-note bw-note--try">Not quite. Have a second go.</p>}
      {show && !looked && (typed === ''
        ? <div className="bw-note bw-look"><b><Tricky word={show} tricky={tricky} /></b><p>Take a good look. When you start typing, the word hides.</p></div>
        : <p className="bw-covered">Covered up. Delete your letters to look again.</p>)}
      {clip && (
        <div className="bw-say">
          <button type="button" className="bw-btn" onMouseDown={keepFocus} onClick={() => onSay(0)}><span aria-hidden="true">🔊</span>Hear it in a sentence</button>
          <button type="button" className="bw-btn bw-btn--line" onMouseDown={keepFocus} onClick={() => onSay(wordStartMs)}>Just the word</button>
        </div>
      )}
      {sentence && <p className="bw-sentence">{sentence}</p>}
    </>
  )
}

function Pieces({ pieces }: { pieces: Piece[] }) {
  return (
    <>
      {/* Read out as one word: the coloured pieces would be spelt out as fragments. */}
      <span className="bw-hidden">{pieces.map((piece) => piece.text).join('')}</span>
      <span aria-hidden="true">
        {pieces.map((piece, index) => piece.kind === 'same' ? piece.text : <span key={index} className={`bw-compare__${piece.kind}`}>{piece.text}</span>)}
      </span>
    </>
  )
}

function Compared({ answered }: { answered: Answered }) {
  const { typed, word } = compare(answered.typed ?? '', answered.text ?? '')
  return (
    <div className="bw-compare">
      <small>You wrote</small><span><Pieces pieces={typed} /></span>
      <small>It’s spelt</small><span><Pieces pieces={word} /></span>
    </div>
  )
}

function Outcome({ answered, go, onNext }: { answered: Answered; go: number; onNext: () => void }) {
  const next = useRef<HTMLButtonElement>(null)
  useEffect(() => { next.current?.focus() }, [])
  const last = !answered.next.question
  const points = answered.points ? ` ${answered.points} points.` : ''
  return (
    <div className="bw-centre">
      {answered.right
        ? (
          <>
            <div className="bw-outcome__sticker"><Sticker word={answered.text!} tricky={answered.tricky} state={answered.shiny ? 'SHINY' : 'GOT'} isNew /></div>
            <h1 className="bw-h2">{answered.shiny ? 'It’s gone shiny!' : go === 1 ? 'Got it first go!' : 'Got it.'}{points}</h1>
            <p>{answered.shiny ? 'You still knew it, weeks later.' : go === 1 ? 'Get it right again in two weeks and it turns shiny.' : 'You’ll see it again soon, so it sticks.'}</p>
          </>
        )
        : (
          <>
            <div className="bw-note bw-note--try"><Compared answered={answered} /></div>
            <h1 className="bw-h2">Not this time.</h1>
            <p>You’ll get another go at this one.</p>
          </>
        )}
      <button ref={next} type="button" data-next className="bw-btn" onClick={onNext}>{last ? 'Finish' : 'Next'}</button>
    </div>
  )
}

const ROWS = ['qwertyuiop', 'asdfghjkl', 'zxcvbnm']

/** Our own letters for touch screens, whose keyboards would offer the spelling. */
function Letters({ spaced, busy, onKey, onCheck }: {
  spaced: boolean; busy: boolean; onKey: (key: string) => void; onCheck: () => void
}) {
  const key = (value: string, label?: string, name?: string) => (
    <button key={value} type="button" className={label ? 'bw-letters__wide' : ''} aria-label={name} onMouseDown={keepFocus} onClick={() => onKey(value)}>{label ?? value}</button>
  )
  return (
    <div className="bw-letters">
      {ROWS.map((row) => <div key={row}>{[...row].map((letter) => key(letter))}</div>)}
      <div>
        {key("'", undefined, 'Apostrophe')}
        {key('-', undefined, 'Hyphen')}
        {spaced && key(' ', 'Space')}
        {key('Backspace', 'Delete')}
        <button type="button" className="bw-letters__wide bw-letters__check" disabled={busy} onMouseDown={keepFocus} onClick={onCheck}>Check</button>
      </div>
    </div>
  )
}

function Finished({ round }: { round: RoundView }) {
  const home = useHome()
  const start = useStartRound()
  const right = round.marks.filter((mark) => mark.right)
  const wrong = round.marks.filter((mark) => !mark.right)
  const test = round.kind === 'TEST'
  const capped = home.data !== undefined && home.data.today >= home.data.dailyLimit
  const suggestion = home.data?.suggestion ?? 'NEW'
  const next = { SCHOOL: 'Practise your school words', AGAIN: 'Go over old words', NEW: 'More new words', NEXT: 'Keep playing' }[suggestion]
  return (
    <div className="bw-round bw-centre">
      <h1 className="bw-h1">{test ? `${right.length} out of ${round.marks.length}` : wrong.length ? 'Nice work.' : 'All stuck in!'}</h1>
      <p className="bw-lead">
        {test ? '' : `${right.length} of ${round.marks.length} right first go. `}
        {round.points > 0 && `${plural(round.points, 'point')} added. `}
        {capped && 'That’s all your points for today. You can keep playing, and new stickers still count.'}
      </p>
      {wrong.length > 0 && (
        <section className="bw-panel bw-finished">
          <h2 className="bw-h2">Ones to look at again</h2>
          <table className="bw-table">
            <thead><tr><th scope="col">You wrote</th><th scope="col">It’s spelt</th></tr></thead>
            <tbody>
              {wrong.map((mark) => {
                const { typed, word } = compare(mark.typed, mark.text)
                return <tr key={mark.text} className="bw-finished__word"><td><Pieces pieces={typed} /></td><td><Pieces pieces={word} /></td></tr>
              })}
            </tbody>
          </table>
        </section>
      )}
      {right.length > 0 && (
        <div className="bw-slots bw-slots--middle">
          {right.map((mark) => <Sticker key={mark.text} word={mark.text} tricky={mark.tricky} state={mark.state} isNew />)}
        </div>
      )}
      {start.error && <Problem error={start.error} />}
      <div className="bw-row bw-row--middle">
        <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => start.mutate({ focus: suggestion })}>{next}</button>
        {suggestion !== 'NEW' && <button type="button" className="bw-btn bw-btn--line" disabled={start.isPending} onClick={() => start.mutate({ focus: 'NEW' })}>New words</button>}
        <Link className="bw-btn bw-btn--line" to="/">Back to this week</Link>
      </div>
    </div>
  )
}
