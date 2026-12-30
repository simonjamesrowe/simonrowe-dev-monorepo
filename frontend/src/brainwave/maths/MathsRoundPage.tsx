import { useCallback, useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, Navigate } from 'react-router-dom'

import { NextUp } from '../NextUp'
import { HOME, MATHS, MATHS_ROUND, useAddPoints, useHome, usePlay, useSend, useStartMaths } from '../play'
import { plural } from '../text'
import type { MathsAnswered, MathsMark, MathsMethod, MathsQuestion, MathsRound } from '../types'
import { Loading, Problem, RoundProgress, type Result } from '../ui'
import { Drawing } from './Drawing'
import { Layout, MathsText, TypedFraction } from './Written'

export function MathsRoundPage() {
  const api = usePlay()
  // Never fetched again by itself: the answers move it on.
  const round = useQuery({ queryKey: MATHS_ROUND, queryFn: api.currentMaths, staleTime: Infinity })
  if (round.error && !round.data) return <Problem error={round.error} onRetry={() => void round.refetch()} />
  if (round.isPending) return <Loading />
  if (!round.data) return <Navigate to="/maths" replace />
  return <Playing key={round.data.roundId} started={round.data} />
}

/** Holds the round itself, for the same reason the spelling round does. */
function Playing({ started }: { started: MathsRound }) {
  const api = usePlay()
  const client = useQueryClient()
  const addPoints = useAddPoints()
  const [round, setRound] = useState(started)
  const [ready, setReady] = useState(started.notepad === 0 || started.question?.position !== 0 || started.question.go > 1)
  const [typed, setTyped] = useState('')
  /** What the question on screen was last answered with, once it has been marked. */
  const [sent, setSent] = useState<string | null>(null)
  const [answered, setAnswered] = useState<MathsAnswered | null>(null)
  const [results, setResults] = useState<Record<number, Result>>({})
  const top = useRef<HTMLDivElement>(null)

  const keep = useCallback((next: MathsRound | null) => {
    if (next) setRound(next)
    client.setQueryData(MATHS_ROUND, next)
  }, [client])
  const moveTo = (next: MathsRound | null) => {
    setAnswered(null)
    setSent(null)
    setTyped('')
    setMessage('')
    keep(next)
    // A long method may have been scrolled down to.
    top.current?.scrollIntoView?.({ block: 'nearest' })
    if (!next?.question) {
      void client.invalidateQueries({ queryKey: HOME })
      void client.invalidateQueries({ queryKey: MATHS })
    }
  }
  const { send, busy, message, setMessage } = useSend(async () => moveTo(await api.currentMaths().catch(() => null)))

  const { question } = round
  if (!question) return <Finished round={round} />
  if (!ready) return <GetReady round={round} onReady={() => setReady(true)} />

  const answer = (given: string | null) => void send(async () => {
    const result = await api.answerMaths(round.roundId, question.position, question.go, given)
    if (result.note) {
      // Not marked, so nothing is lost and what they typed stays for them to put right.
      setMessage(result.note)
      return
    }
    if (result.right === null) {
      setResults((held) => ({ ...held, [question.position]: 'done' }))
      moveTo(result.next)
      return
    }
    addPoints(result.points)
    setSent(given)
    setTyped('')
    if (result.again) {
      keep(result.next)
      return
    }
    setAnswered(result)
    const how = !result.right ? 'missed' : question.go === 1 ? 'first' : 'second'
    setResults((held) => ({ ...held, [question.position]: how }))
  })

  return (
    <div className="bw-round" ref={top}>
      <p className="bw-round__why"><b>{question.skill}</b> <span className="bw-soft">Question {question.position + 1} of {round.total}</span></p>
      <RoundProgress of="Question" position={question.position} total={round.total} results={results} />
      <div className="bw-ask">
        <p className={`bw-chip ${question.notepad ? 'bw-chip--look' : ''}`}>{question.notepad ? '✏️ Work it out in your notepad' : 'Do this one in your head'}</p>
        {question.picture && <Drawing picture={question.picture} />}
        <h1 className={question.text.length > 60 ? 'bw-ask__long' : ''}><MathsText text={question.text} /></h1>
      </div>
      {answered
        ? <Outcome question={question} answered={answered} typed={sent} onNext={() => moveTo(answered.next)} />
        : (
          <AnswerForm
            // A fresh box for each question and each go, so it takes the keyboard again.
            key={`${question.position}-${question.go}`}
            question={question} test={round.kind === 'TEST'} typed={typed} sent={sent} busy={busy} message={message}
            onType={setTyped} onAnswer={answer}
          />
        )}
    </div>
  )
}

/** Holding Enter to do one thing must not also do the next. */
const once = (event: KeyboardEvent) => {
  if (event.key === 'Enter' && event.repeat) event.preventDefault()
}

function GetReady({ round, onReady }: { round: MathsRound; onReady: () => void }) {
  const { notepad, total, kind } = round
  return (
    <div className="bw-round bw-centre">
      <h1 className="bw-h1">Grab your notepad and a pencil</h1>
      <p className="bw-lead">
        {notepad === total ? 'You’ll work all of these out on paper.' : `You’ll need them for ${notepad} of these ${total} questions. The rest you can do in your head.`}
        {kind === 'TEST' && ' It’s one go each, and you see how you did at the end.'}
      </p>
      <ol className="bw-paper bw-pad">
        <li>Write the question number.</li>
        <li>Set it out, one digit in each square.</li>
        <li>Type your answer here.</li>
      </ol>
      <button type="button" className="bw-btn" autoFocus onKeyDown={once} onClick={onReady}>I’ve got them</button>
    </div>
  )
}

function AnswerForm({ question, test, typed, sent, busy, message, onType, onAnswer }: {
  question: MathsQuestion; test: boolean; typed: string; sent: string | null; busy: boolean; message: string
  onType: (typed: string) => void; onAnswer: (typed: string | null) => void
}) {
  const first = useRef<HTMLInputElement>(null)
  useEffect(() => { first.current?.focus() }, [])
  const { ask, choices, before, after, go, hint } = question
  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (typed.trim()) onAnswer(typed)
  }
  return (
    <form className="bw-round" onSubmit={submit} onKeyDown={once}>
      {go === 2 && (
        <div className="bw-note bw-note--try" role="status">
          <p><b>Not quite.</b>{sent && <> You put <b><MathsText text={sent} /></b>.</>} Have a second go.</p>
          {hint && <p><MathsText text={hint} /></p>}
        </div>
      )}
      {ask === 'CHOICE'
        ? (
          <fieldset className="bw-choices">
            <legend className="bw-hidden">Choose your answer</legend>
            {choices.map((choice, index) => (
              <label key={choice}>
                <input ref={index === 0 ? first : undefined} type="radio" name="answer" value={choice} checked={typed === choice} onChange={() => onType(choice)} />
                <span><MathsText text={choice} /></span>
              </label>
            ))}
          </fieldset>
        )
        : (
          <>
            <div className="bw-answer">
              {before && <span aria-hidden="true">{before}</span>}
              <input
                ref={first} aria-label={after ? `Your answer, in ${after}` : 'Your answer'} value={typed} onChange={(event) => onType(event.target.value)}
                inputMode={ask === 'NUMBER' ? 'decimal' : 'text'} autoComplete="off" autoCorrect="off" spellCheck={false} maxLength={20}
              />
              {after && <span aria-hidden="true">{after}</span>}
            </div>
            {ask === 'FRACTION' && (typed.includes('/')
              ? <TypedFraction typed={typed} />
              : <p className="bw-keys">Type three quarters as <kbd>3/4</kbd> and one and a half as <kbd>1 1/2</kbd></p>)}
          </>
        )}
      <p className="bw-round__message" role="status">{message}</p>
      <div className="bw-row bw-row--middle">
        <button type="submit" className="bw-btn" disabled={busy || !typed.trim()}>Check</button>
        <button type="button" className="bw-btn bw-btn--line" disabled={busy} onClick={() => onAnswer(null)}>{test ? 'Skip it' : 'Show me how'}</button>
      </div>
    </form>
  )
}

function Outcome({ question, answered, typed, onNext }: {
  question: MathsQuestion; answered: MathsAnswered; typed: string | null; onNext: () => void
}) {
  const next = useRef<HTMLButtonElement>(null)
  // Without scrolling: the answer is above the button, and it is what they need to see first.
  useEffect(() => { next.current?.focus({ preventScroll: true }) }, [])
  const { right, points, became, method } = answered
  return (
    <div className="bw-round bw-centre">
      <div role="status" className="bw-centre">
        <h2 className="bw-h1 bw-h1--small">
          {right ? question.go === 1 ? 'Got it first go!' : 'Got it.' : typed === null ? 'Here’s how.' : 'Not this time.'}
          {points > 0 && ` ${points} points.`}
        </h2>
        {!right && typed !== null && <p>You put <b><MathsText text={typed} /></b>.</p>}
        {became === 'GOT' && <p className="bw-note bw-note--got">You’ve got <b>{question.skill}</b>! Still know it in two weeks and it turns shiny.</p>}
        {became === 'SHINY' && <p className="bw-note bw-note--shiny"><b>{question.skill}</b> has gone shiny! You still knew it, weeks later.</p>}
      </div>
      {method && (right && question.go === 1
        ? <details className="bw-how"><summary>See one way to do it</summary><Method method={method} question={question} /></details>
        : (
          <>
            <Method method={method} question={question} />
            {question.notepad && !right && (
              <p>{typed === null ? 'Try setting it out like this in your notepad.' : 'Check it against your notepad. Can you find where yours went a different way?'}</p>
            )}
          </>
        ))}
      <button ref={next} type="button" className="bw-btn" onKeyDown={once} onClick={onNext}>{answered.next.question ? 'Next' : 'Finish'}</button>
    </div>
  )
}

/** An answer with its pound sign or its unit. */
function Whole({ answer, before, after }: { answer: string; before: string | null; after: string | null }) {
  return <>{before}<MathsText text={answer} />{after && (['°', '°C', '%', 'p'].includes(after) ? after : ` ${after}`)}</>
}

function Method({ method: { answer, steps, layout }, question }: {
  method: MathsMethod; question: Pick<MathsQuestion, 'before' | 'after'>
}) {
  return (
    <div className="bw-method">
      <p className="bw-method__answer">The answer is <b><Whole answer={answer} before={question.before} after={question.after} /></b></p>
      {layout && <Layout layout={layout} />}
      <ol className={steps.length === 1 ? 'bw-method__one' : ''}>{steps.map((step, index) => <li key={index}><MathsText text={step} /></li>)}</ol>
    </div>
  )
}

function Finished({ round }: { round: MathsRound }) {
  const home = useHome()
  const start = useStartMaths()
  const wrong = round.marks.filter((mark) => !mark.right)
  const right = round.marks.length - wrong.length
  const test = round.kind === 'TEST'
  const capped = home.data !== undefined && home.data.today >= home.data.dailyLimit
  return (
    <div className="bw-round bw-centre">
      <h1 className="bw-h1">{test ? `${right} out of ${round.marks.length}` : !wrong.length ? 'Every one right!' : right ? 'Nice work.' : 'Good practice.'}</h1>
      <p className="bw-lead">
        {!test && `${right} of ${round.marks.length} right first go. `}
        {round.points > 0 && `${plural(round.points, 'point')} added. `}
        {capped && 'That’s all your points for today. You can keep playing, and skills you get still count.'}
      </p>
      {wrong.length > 0 && (
        <section className="bw-panel bw-finished">
          <h2 className="bw-h2">Ones to look at again</h2>
          {round.notepad > 0 && <p>Try each one again in your notepad before you look.</p>}
          <ul className="bw-again">{wrong.map((mark, index) => <Again key={index} mark={mark} />)}</ul>
        </section>
      )}
      {start.error && <Problem error={start.error} />}
      <div className="bw-row bw-row--middle">
        <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => start.mutate({})}>More maths</button>
        {wrong.length > 0 && (
          <button type="button" className="bw-btn bw-btn--line" disabled={start.isPending} onClick={() => start.mutate({ skill: wrong[0].key })}>Practise {wrong[0].skill}</button>
        )}
        <NextUp after="MATHS" />
        <Link className="bw-btn bw-btn--line" to="/maths">All the skills</Link>
        <Link className="bw-btn bw-btn--line" to="/">Back to this week</Link>
      </div>
    </div>
  )
}

function Again({ mark }: { mark: MathsMark }) {
  return (
    <li>
      <span className="bw-soft">{mark.skill}</span>
      {mark.picture && <Drawing picture={mark.picture} />}
      <b><MathsText text={mark.text} /></b>
      <span>{mark.typed === null ? 'You didn’t answer this one.' : <>You put <b><Whole answer={mark.typed} before={mark.before} after={mark.after} /></b>.</>}</span>
      <details className="bw-how"><summary>Show me how</summary><Method method={mark.method} question={mark} /></details>
    </li>
  )
}
