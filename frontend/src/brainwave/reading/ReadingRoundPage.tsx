import { useCallback, useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, Navigate } from 'react-router-dom'

import { NextUp } from '../NextUp'
import { useReadAloud } from '../player'
import { HOME, READING, READING_ROUND, useAddPoints, useHome, usePlay, useReading, useSend, useStartReading } from '../play'
import { plural } from '../text'
import type { ReadingAnswered, ReadingMark, ReadingRound, StoryQuestion, StoryText as Story } from '../types'
import { Loading, Problem, RoundProgress, type Result } from '../ui'
import { Book } from './ReadingPage'
import { StoryText } from './StoryText'

const NONE: number[] = []

export function ReadingRoundPage() {
  const api = usePlay()
  // Never fetched again by itself: the answers move it on.
  const round = useQuery({ queryKey: READING_ROUND, queryFn: api.currentReading, staleTime: Infinity })
  if (round.error && !round.data) return <Problem error={round.error} onRetry={() => void round.refetch()} />
  if (round.isPending) return <Loading />
  if (!round.data) return <Navigate to="/reading" replace />
  return <Playing key={round.data.roundId} started={round.data} />
}

/** Holds the round itself, for the same reason the spelling round does. */
function Playing({ started }: { started: ReadingRound }) {
  const api = usePlay()
  const client = useQueryClient()
  const addPoints = useAddPoints()
  const [round, setRound] = useState(started)
  const [reading, setReading] = useState(started.question?.position === 0 && started.question.go === 1)
  /** A choice, a word, or a sentence's number. */
  const [typed, setTyped] = useState('')
  /** What the question on screen was last answered with, once it has been marked. */
  const [sent, setSent] = useState<string | null>(null)
  const [answered, setAnswered] = useState<ReadingAnswered | null>(null)
  const [results, setResults] = useState<Record<number, Result>>({})
  // The story never changes during a round, so the first copy is the one used throughout.
  const { story } = started
  const aloud = useReadAloud(api.clip, story.clip, story.startsMs)

  const keep = useCallback((next: ReadingRound | null) => {
    if (next) setRound(next)
    client.setQueryData(READING_ROUND, next)
  }, [client])
  const moveTo = (next: ReadingRound | null) => {
    setAnswered(null)
    setSent(null)
    setTyped('')
    setMessage('')
    keep(next)
    if (!next?.question) {
      aloud.pause()
      void client.invalidateQueries({ queryKey: HOME })
      void client.invalidateQueries({ queryKey: READING })
    }
  }
  const { send, busy, message, setMessage } = useSend(async () => moveTo(await api.currentReading().catch(() => null)))

  const { question } = round
  if (!question) return <Finished round={round} />

  const title = <><h1 className="bw-h1 bw-h1--small">{story.title}</h1><p className="bw-soft">{story.from}</p></>
  if (reading) {
    const done = () => {
      aloud.pause()
      setReading(false)
      window.scrollTo?.({ top: 0 })
    }
    return (
      <article className="bw-reading bw-reading--alone">
        <header>{title}</header>
        <ReadAloud story={story} aloud={aloud} clickable />
        <StoryText story={story} saying={aloud.sentence} onHear={story.clip ? aloud.readFrom : undefined} />
        <footer className="bw-centre">
          <p>Next: {plural(round.total, 'question')} about it. You can look back at the {story.verse ? 'poem' : 'story'} whenever you like.</p>
          <button type="button" className="bw-btn" onClick={done}>I’ve read it</button>
        </footer>
      </article>
    )
  }

  const answer = (given: string | null) => void send(async () => {
    const result = await api.answerReading(round.roundId, question.position, question.go, given)
    if (result.note) {
      // Not marked, so nothing is lost and what they typed stays for them to put right.
      setMessage(result.note)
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
  const picking = question.ask === 'SENTENCE' && !answered
  const sentences = story.paragraphs.flat()
  const words = (given: string | null) => given !== null && question.ask === 'SENTENCE' ? sentences[Number(given)] : given

  return (
    <div className="bw-reading">
      <section className="bw-reading__ask" aria-label="Question">
        <p><b>{question.skill}</b> <span className="bw-soft">Question {question.position + 1} of {round.total}</span></p>
        <RoundProgress of="Question" position={question.position} total={round.total} results={results} />
        <h2 className="bw-reading__question">{question.text}</h2>
        {answered
          ? <Outcome answered={answered} go={question.go} typed={words(sent)} onNext={() => moveTo(answered.next)} />
          : (
            <AnswerForm
              // Fresh for each question and each go, so it takes the keyboard again.
              key={`${question.position}-${question.go}`}
              question={question} verse={story.verse} typed={typed} shown={words(typed || null)} sent={words(sent)} busy={busy} message={message}
              onType={setTyped} onAnswer={answer}
            />
          )}
      </section>
      <article>
        <header>{title}</header>
        <ReadAloud story={story} aloud={aloud} />
        <StoryText
          // Paused, the mark would look like part of the question.
          story={story} saying={aloud.playing ? aloud.sentence : null}
          evidence={answered?.answer?.evidence ?? NONE} look={answered ? NONE : question.look}
          picking={picking ? {
            chosen: typed === '' ? null : Number(typed), onPick: (sentence) => setTyped(String(sentence)),
            label: story.verse ? 'Lines of the poem' : 'Sentences in the story',
          } : undefined}
        />
      </article>
    </div>
  )
}

function ReadAloud({ story, aloud, clickable = false }: {
  story: Story; aloud: ReturnType<typeof useReadAloud>; clickable?: boolean
}) {
  if (!story.clip) return null
  const { sentence, playing, failed, readFrom, pause } = aloud
  return (
    <div className="bw-aloud">
      <button type="button" className="bw-btn bw-btn--line" onClick={() => playing ? pause() : readFrom(sentence ?? 0)}>
        <span aria-hidden="true">{playing ? '❚❚' : '🔊'}</span>{playing ? 'Pause' : sentence === null ? 'Read it to me' : 'Carry on reading'}
      </button>
      {!playing && sentence !== null && <button type="button" className="bw-link" onClick={() => readFrom(0)}>Start again</button>}
      {failed ? <span role="alert">The sound didn’t load. Press the button to try again.</span>
        : clickable && <span className="bw-soft">Or click a {story.verse ? 'line' : 'sentence'} to hear it from there.</span>}
    </div>
  )
}

/** Holding Enter to do one thing must not also do the next. */
const once = (event: KeyboardEvent) => {
  if (event.key === 'Enter' && event.repeat) event.preventDefault()
}

function AnswerForm({ question, verse, typed, shown, sent, busy, message, onType, onAnswer }: {
  question: StoryQuestion; verse: boolean; typed: string; shown: string | null; sent: string | null; busy: boolean; message: string
  onType: (typed: string) => void; onAnswer: (typed: string | null) => void
}) {
  const first = useRef<HTMLInputElement>(null)
  // Without scrolling, which would lose their place in the story.
  useEffect(() => { first.current?.focus({ preventScroll: true }) }, [])
  const { ask, choices, go, hint } = question
  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (typed.trim()) onAnswer(typed)
  }
  return (
    <form onSubmit={submit} onKeyDown={once}>
      {go === 2 && (
        <div className="bw-note bw-note--try" role="status">
          <p><b>Not quite.</b>{sent && <> You {ask === 'WORD' ? 'put' : 'chose'} <b>{sent}</b></>}</p>
          <p>Have a second go. {hint}</p>
        </div>
      )}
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
      <p className="bw-round__message" role="status">{message}</p>
      <div className="bw-row">
        <button type="submit" className="bw-btn" disabled={busy || !typed.trim()}>Check</button>
        <button type="button" className="bw-btn bw-btn--line" disabled={busy} onClick={() => onAnswer(null)}>Show me</button>
      </div>
    </form>
  )
}

function Outcome({ answered, go, typed, onNext }: { answered: ReadingAnswered; go: number; typed: string | null; onNext: () => void }) {
  const next = useRef<HTMLButtonElement>(null)
  useEffect(() => { next.current?.focus({ preventScroll: true }) }, [])
  const { right, points, answer, finished } = answered
  return (
    <div className="bw-reading__outcome">
      <div role="status">
        <h3 className="bw-h2">
          {right ? go === 1 ? 'Got it first go!' : 'Got it.' : typed === null ? 'Here’s the answer.' : 'Not this time.'}
          {points > 0 && ` ${points} points.`}
        </h3>
        {!right && typed !== null && <p>Your answer: {typed}</p>}
      </div>
      {answer && <Because answer={answer} />}
      {answer && answer.evidence.length > 0 && <p className="bw-soft">The part that shows it is marked in green.</p>}
      {finished && <p className="bw-note bw-note--shiny">That’s every question about this story. It’s gone <b>shiny</b>!</p>}
      <button ref={next} type="button" className="bw-btn" onKeyDown={once} onClick={onNext}>{answered.next.question ? 'Next' : 'Finish'}</button>
    </div>
  )
}

function Because({ answer: { answer, because } }: Pick<ReadingMark, 'answer'>) {
  return <div className="bw-note bw-note--got"><p><b>{answer}</b></p><p>{because}</p></div>
}

function Finished({ round: { story, marks, points } }: { round: ReadingRound }) {
  const home = useHome()
  const reading = useReading()
  const start = useStartReading()
  const wrong = marks.filter((mark) => !mark.right)
  const right = marks.length - wrong.length
  const capped = home.data !== undefined && home.data.today >= home.data.dailyLimit
  const cover = reading.data?.read.find((each) => each.id === story.id)
  const next = reading.data?.next
  return (
    <div className="bw-round bw-centre">
      <h1 className="bw-h1">{!wrong.length ? 'Every one right!' : right ? 'Nice reading.' : 'Good practice.'}</h1>
      <p className="bw-lead">
        {right} of {marks.length} right first go.
        {points > 0 && ` ${plural(points, 'point')} added.`}
        {capped && ' That’s all your points for today. You can keep playing, and questions you get still count.'}
      </p>
      {cover && !reading.isFetching && <><div className="bw-finished__book"><Book cover={cover} /></div><p>{cover.got === cover.questions ? 'You’ve got every question about this story, and it’s shiny.' : cover.got === 0 ? 'Read it again another day, and you’ll get different questions.' : `You’ve got ${cover.got} of this story’s ${plural(cover.questions, 'question')}.`}</p></>}
      {wrong.length > 0 && (
        <section className="bw-panel bw-finished">
          <h2 className="bw-h2">Ones to look at again</h2>
          <ul className="bw-again">
            {wrong.map((mark) => (
              <li key={mark.text}>
                <span className="bw-soft">{mark.skill}</span>
                <b>{mark.text}</b>
                <span>{mark.typed === null ? 'You asked to see this one.' : `Your answer: ${mark.typed}`}</span>
                <Because answer={mark.answer} />
              </li>
            ))}
          </ul>
        </section>
      )}
      {start.error && <Problem error={start.error} />}
      <div className="bw-row bw-row--middle">
        {next && <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => start.mutate({ story: next.id })}>{next.id === story.id ? 'Read it again' : `Next story: ${next.title}`}</button>}
        <NextUp after="READING" />
        <Link className="bw-btn bw-btn--line" to="/reading">All your stories</Link>
        <Link className="bw-btn bw-btn--line" to="/">Back to this week</Link>
      </div>
    </div>
  )
}
