import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, Navigate, useParams } from 'react-router-dom'

import { BrainwaveError } from '../api'
import { HOME, PAPER, PAPERS, usePlay } from '../play'
import { Because } from '../reading/ReadingRoundPage'
import { StoryAnswerBox } from '../reading/StoryAnswerBox'
import { StoryText } from '../reading/StoryText'
import { AnswerBox, Passage } from '../skills/AnswerBox'
import { answerable, startsWith } from '../skills/answers'
import { Drawing } from '../skills/Drawing'
import { Again } from '../skills/SkillRoundPage'
import { MathsText } from '../skills/Written'
import { chime } from '../sounds'
import { plural } from '../text'
import type { Paper, PaperQuestion } from '../types'
import { Loading, Problem } from '../ui'

const NONE: number[] = []
/** Typing is sent once it pauses. */
const PAUSE = 700
const RETRY = 4000

/** The paper being sat, or with an id one already marked. */
export function PaperPage() {
  const { id } = useParams()
  const api = usePlay()
  // Never fetched again by itself: what is on this screen is ahead of the server.
  const paper = useQuery({
    queryKey: id ? [...PAPER, id] : PAPER, queryFn: () => id ? api.pastPaper(id) : api.currentPaper(), staleTime: Infinity,
  })
  if (paper.error && !paper.data) return <Problem error={paper.error} onRetry={() => void paper.refetch()} />
  if (paper.isPending) return <Loading />
  if (!paper.data) return <Navigate to="/sats" replace />
  return paper.data.marks.length > 0 ? <Marked paper={paper.data} /> : <Sitting key={paper.data.id} paper={paper.data} />
}

const clock = (seconds: number) => `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`

/** What a question starts with, which is what is in its box until something is typed. */
const blank = ({ skill }: PaperQuestion) => skill ? startsWith(skill) : ''
const done = (question: PaperQuestion, typed: string) => question.skill ? answerable(question.skill, typed) : typed.trim() !== ''

function Sitting({ paper }: { paper: Paper }) {
  const api = usePlay()
  const client = useQueryClient()
  const { id, questions, stories } = paper
  const [typed, setTyped] = useState(() => questions.map((question) => question.typed ?? blank(question)))
  const [at, setAt] = useState(() => Math.max(0, questions.findIndex((question) => question.typed === null)))
  const [asking, setAsking] = useState(false)
  const [finishing, setFinishing] = useState(false)
  const [problem, setProblem] = useState<Error | null>(null)
  const [saved, setSaved] = useState(true)
  const [endsAt] = useState(() => Date.now() + paper.secondsLeft * 1000)
  const [left, setLeft] = useState(paper.secondsLeft)

  // Answers not yet with the server, by question. Only the latest for each is ever sent.
  const waiting = useRef(new Map<number, string>())
  const sending = useRef<Promise<void> | null>(null)
  const timer = useRef(0)

  const show = useCallback((marked: Paper | null) => {
    client.setQueryData(PAPER, marked)
    void client.invalidateQueries({ queryKey: PAPERS })
    void client.invalidateQueries({ queryKey: HOME })
  }, [client])

  /** Sends what is waiting, one at a time. Whatever fails goes back to wait, unless it has been changed since. */
  const flush = useCallback((): Promise<void> => {
    window.clearTimeout(timer.current)
    sending.current ??= (async () => {
      try {
        while (waiting.current.size > 0) {
          const [position, answer] = waiting.current.entries().next().value!
          waiting.current.delete(position)
          try {
            await api.answerPaper(id, position, answer)
          } catch (error) {
            if (!waiting.current.has(position)) waiting.current.set(position, answer)
            throw error
          }
        }
        setSaved(true)
      } finally {
        sending.current = null
      }
    })()
    return sending.current
  }, [api, id])

  const later = useCallback((after: number) => {
    window.clearTimeout(timer.current)
    timer.current = window.setTimeout(() => {
      flush().catch((error: unknown) => {
        // The time ran out, or it was handed in from another tab, so show how it went.
        if (error instanceof BrainwaveError && error.status === 409) {
          waiting.current.clear()
          void api.currentPaper().then(async (now) => show(now ?? await api.pastPaper(id))).catch(() => undefined)
          return
        }
        setSaved(false)
        later(RETRY)
      })
    }, after)
  }, [api, flush, id, show])

  const answer = (value: string) => {
    setTyped((held) => held.map((each, index) => index === at ? value : each))
    // Half an answer, such as one of two words, is not one yet.
    waiting.current.set(at, done(questions[at], value) ? value : '')
    later(PAUSE)
  }
  const goTo = (position: number) => {
    setAt(position)
    setAsking(false)
    if (waiting.current.size > 0) later(0)
  }

  const finish = useCallback(async () => {
    setFinishing(true)
    setProblem(null)
    try {
      // At the end of the time a late answer is refused, and the paper is handed in without it.
      await flush().catch((error: unknown) => {
        if (!(error instanceof BrainwaveError) || error.status !== 409) throw error
      })
      waiting.current.clear()
      show(await api.finishPaper(id))
      chime('finish')
      window.scrollTo?.({ top: 0 })
    } catch (error) {
      setProblem(error as Error)
      setFinishing(false)
    }
  }, [api, flush, id, show])

  useEffect(() => {
    const tick = window.setInterval(() => {
      const now = Math.max(0, Math.round((endsAt - Date.now()) / 1000))
      setLeft(now)
      if (now === 0) {
        window.clearInterval(tick)
        void finish()
      }
    }, 500)
    return () => window.clearInterval(tick)
  }, [endsAt, finish])

  useEffect(() => {
    // Leaving the page sends what is waiting, and stops the timer.
    const held = { waiting: waiting.current, timer }
    return () => {
      window.clearTimeout(held.timer.current)
      if (held.waiting.size > 0) void flush().catch(() => undefined)
    }
  }, [flush])

  const question = questions[at]
  const empty = questions.flatMap((each, index) => done(each, typed[index]) ? [] : [index])
  const last = at === questions.length - 1
  const story = question.storyId ? stories.find((each) => each.id === question.storyId) : undefined
  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (last) setAsking(true)
    else goTo(at + 1)
  }

  if (left === 0 && !problem) return <div className="bw-round bw-centre"><h1 className="bw-h1">Time’s up!</h1><p className="bw-lead" role="status">Marking your paper…</p></div>

  const form = (
    <form className="bw-sat__form" onSubmit={submit}>
      <p><b>Question {at + 1}</b> <span className="bw-soft">of {questions.length}</span></p>
      {question.skill && (
        <div className="bw-ask">
          <h2 className={question.skill.text.length > 60 || question.skill.passage ? 'bw-ask__long' : ''}><MathsText text={question.skill.text} /></h2>
          {question.skill.picture && <Drawing picture={question.skill.picture} />}
          {question.skill.passage && !['PICK', 'FIX'].includes(question.skill.ask) && <Passage text={question.skill.passage} />}
        </div>
      )}
      {question.skill && <AnswerBox key={at} question={question.skill} typed={typed[at]} onType={answer} />}
      {question.reading && story && (
        <>
          <h2 className="bw-reading__question">{question.reading.text}</h2>
          <StoryAnswerBox
            key={at} question={question.reading} verse={story.verse} typed={typed[at]} onType={answer}
            shown={question.reading.ask === 'SENTENCE' && typed[at] !== '' ? story.paragraphs.flat()[Number(typed[at])] : null}
          />
        </>
      )}
      <div className="bw-row">
        <button type="button" className="bw-btn bw-btn--line" disabled={at === 0} onClick={() => goTo(at - 1)}>Back</button>
        <button type="submit" className="bw-btn">{last ? 'Finish' : 'Next'}</button>
      </div>
    </form>
  )

  return (
    <div className={story ? 'bw-sat bw-sat--read' : 'bw-sat'}>
      <header className="bw-sat__top">
        <h1 className="bw-h2 bw-grow">{paper.title}</h1>
        {!saved && <span className="bw-chip bw-chip--look" role="status">Not saved yet. Trying again…</span>}
        <span className={`bw-sat__clock ${left <= 60 ? 'bw-sat__clock--low' : ''}`} role="timer" aria-label={`${clock(left)} left`}>{clock(left)}</span>
        <button type="button" className="bw-btn bw-btn--line" onClick={() => setAsking(true)}>Hand it in</button>
      </header>
      <nav aria-label="Questions" className="bw-sat__strip">
        {questions.map((each, index) => (
          <button
            key={index} type="button" aria-current={index === at ? 'step' : undefined} className={done(each, typed[index]) ? 'bw-sat__done' : ''}
            aria-label={`Question ${index + 1}, ${done(each, typed[index]) ? 'answered' : 'not answered'}`} onClick={() => goTo(index)}
          >{index + 1}</button>
        ))}
      </nav>
      {problem && <Problem error={problem} onRetry={() => void finish()} />}
      {asking && (
        <section className="bw-note bw-note--try" role="alertdialog" aria-label="Hand it in?">
          <p><b>{empty.length === 0 ? 'You’ve answered every question.' : `You haven’t answered ${plural(empty.length, 'question')} yet.`}</b> There’s {clock(left)} left to check your work.</p>
          <div className="bw-row">
            <button type="button" className="bw-btn" disabled={finishing} autoFocus={empty.length === 0} onClick={() => void finish()}>Hand it in and mark it</button>
            <button type="button" className="bw-btn bw-btn--line" autoFocus={empty.length > 0} onClick={() => empty.length > 0 ? goTo(empty[0]) : setAsking(false)}>{empty.length > 0 ? 'Go to the first one' : 'Keep checking'}</button>
          </div>
        </section>
      )}
      {story ? (
        <div className="bw-reading">
          <section className="bw-reading__ask" aria-label="Question">{form}</section>
          <article>
            <header><h2 className="bw-h1 bw-h1--small">{story.title}</h2><p className="bw-soft">{story.from}</p></header>
            <StoryText
              story={story} evidence={NONE} look={question.reading!.look}
              picking={question.reading!.ask === 'SENTENCE' ? {
                chosen: typed[at] === '' ? null : Number(typed[at]), onPick: (sentence) => answer(String(sentence)),
                label: story.verse ? 'Lines of the poem' : 'Sentences in the story',
              } : undefined}
            />
          </article>
        </div>
      ) : form}
    </div>
  )
}

function Marked({ paper: { title, right, total, points, marks } }: { paper: Paper }) {
  const wrong = marks.filter((mark) => !mark.right)
  return (
    <div className="bw-round bw-centre">
      <h1 className="bw-h1">{right} out of {total}</h1>
      <p className="bw-lead">{title}. {points > 0 && `${plural(points, 'point')} added. `}{wrong.length === 0 ? 'Every one right!' : 'What you missed will come round again in your practice.'}</p>
      {wrong.length > 0 && (
        <section className="bw-panel bw-finished">
          <h2 className="bw-h2">Ones to look at again</h2>
          <ul className="bw-again">
            {wrong.map(({ skill, reading }, index) => skill ? <Again key={index} mark={skill} /> : reading && (
              <li key={index}>
                <span className="bw-soft">{reading.skill}</span>
                <b>{reading.text}</b>
                <span>{reading.typed === null ? 'You left this one out.' : `Your answer: ${reading.typed}`}</span>
                <Because answer={reading.answer} />
              </li>
            ))}
          </ul>
        </section>
      )}
      <div className="bw-row bw-row--middle">
        <Link className="bw-btn" to="/sats">All the papers</Link>
        <Link className="bw-btn bw-btn--line" to="/">Back to this week</Link>
      </div>
    </div>
  )
}
