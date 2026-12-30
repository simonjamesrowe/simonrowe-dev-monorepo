import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useNavigate, useParams } from 'react-router-dom'

import { StoryText } from '../reading/StoryText'
import { plural } from '../text'
import type { CheckedQuestion, Family, ListedStory, StoryStatus, WholeStory } from '../types'
import { Loading, Problem } from '../ui'
import { FAMILY, shortOfStories, useFamilyApi } from './family'

const STORIES = ['stories']
const BASE = '/grown-ups/stories'

function useStories() {
  const api = useFamilyApi()
  return useQuery({ queryKey: STORIES, queryFn: api.stories })
}

export function Stories({ family }: { family: Family }) {
  const stories = useStories()
  if (stories.error && !stories.data) return <Problem error={stories.error} onRetry={() => void stories.refetch()} />
  if (!stories.data) return <Loading />
  const { data } = stories
  const short = shortOfStories(family)
  const waiting = data.filter((story) => story.status === 'WAITING')
  const list = (heading: string, shown: ListedStory[]) => shown.length > 0 && (
    <section className="bw-panel">
      <h2 className="bw-h2">{heading}</h2>
      <ul className="bw-check">
        {shown.map((story) => (
          <li key={story.id} className="bw-row">
            <span className="bw-grow"><b>{story.title}</b> <span className="bw-chip">Years {story.band}</span><br /><span className="bw-soft">{story.about} {story.from}.</span></span>
            <Link className="bw-btn bw-btn--line" to={`${BASE}/${story.id}`} aria-label={`Open ${story.title}`}>{story.status === 'WAITING' ? 'Read it' : 'Open'}</Link>
          </li>
        ))}
      </ul>
    </section>
  )
  return (
    <>
      <h1 className="bw-h1">Stories</h1>
      <p className="bw-lead">
        No child sees a story until you’ve read it and approved it. It takes about three minutes each. Each child gets three new ones a week, then old ones come round again with different questions.
      </p>
      {family.children.length > 0 && (
        <ul className="bw-note bw-supply">
          {family.children.map((child) => (
            <li key={child.id}>
              <b>{child.nickname}</b> has {child.storyWeeks === 0 ? 'less than a week' : plural(child.storyWeeks, 'week')} of new stories.
              {short.includes(child) && ' Approve some more when you can.'}
            </li>
          ))}
        </ul>
      )}
      <div className="bw-stack">
        {list(`Waiting for you (${waiting.length})`, waiting)}
        {list('Approved', data.filter((story) => story.status === 'APPROVED'))}
        {list('Left out', data.filter((story) => story.status === 'LEFT_OUT'))}
      </div>
    </>
  )
}

export function StoryCheck() {
  const { id = '' } = useParams()
  const api = useFamilyApi()
  const whole = useQuery({ queryKey: ['story', id], queryFn: () => api.story(id) })
  if (whole.error && !whole.data) return <Problem error={whole.error} onRetry={() => void whole.refetch()} />
  if (!whole.data) return <Loading />
  return <Reading key={id} whole={whole.data} />
}

const SAYS: Record<StoryStatus, string> = {
  WAITING: 'Waiting for you to read it', APPROVED: 'Approved', LEFT_OUT: 'Left out',
}

function Reading({ whole }: { whole: WholeStory }) {
  const { story, verse, paragraphs, questions } = whole
  const api = useFamilyApi()
  const client = useQueryClient()
  const navigate = useNavigate()
  const stories = useStories()
  const [evidence, setEvidence] = useState<{ number: number; sentences: number[] } | null>(null)
  const keep = (changed: WholeStory) => {
    client.setQueryData(['story', story.id], changed)
    client.setQueryData<ListedStory[]>(STORIES, (held) => held?.map((each) => each.id === story.id ? changed.story : each))
    void client.invalidateQueries({ queryKey: FAMILY })
  }
  const next = stories.data?.find((each) => each.status === 'WAITING' && each.id !== story.id)
  const decide = useMutation({
    mutationFn: (status: StoryStatus) => api.decideStory(story.id, status),
    onSuccess: (changed) => {
      const first = story.status === 'WAITING'
      keep(changed)
      if (!first) return
      navigate(next ? `${BASE}/${next.id}` : BASE)
      window.scrollTo?.({ top: 0 })
    },
  })
  const takeOut = useMutation({
    mutationFn: ({ number, leftOut }: CheckedQuestion) => api.takeOutQuestion(story.id, number, !leftOut),
    onSuccess: keep,
  })
  const then = story.status === 'WAITING' && next ? ', then the next one' : ''
  return (
    <>
      <p><Link to={BASE}>All stories</Link></p>
      <h1 className="bw-h1">{story.title}</h1>
      <p className="bw-lead">Years {story.band}. {story.from}. <span className={`bw-chip ${story.status === 'APPROVED' ? 'bw-chip--good' : story.status === 'WAITING' ? 'bw-chip--look' : ''}`}>{SAYS[story.status]}</span></p>
      <div className="bw-cols">
        <section className="bw-panel bw-beside"><StoryText story={{ verse, paragraphs }} evidence={evidence?.sentences} /></section>
        <section className="bw-panel">
          <h2 className="bw-h2">The questions</h2>
          <p className="bw-soft">Four are asked each time. The right answers are in bold.</p>
          <ol className="bw-questions">
            {questions.map((question) => (
              <li key={question.number} className={question.leftOut ? 'bw-questions__out' : ''}>
                <span className="bw-soft">{question.skill}</span>
                <p>{question.text}</p>
                {question.ask === 'CHOICE' && <ul>{question.choices.map((choice) => <li key={choice}>{question.answers.includes(choice) ? <b>{choice}</b> : choice}</li>)}</ul>}
                {question.ask === 'WORD' && <p><b>{question.answers.join(' or ')}</b></p>}
                {question.ask === 'SENTENCE' && <p><b>{paragraphs.flat()[question.evidence[0]]}</b></p>}
                <p className="bw-soft">{question.because}</p>
                <div className="bw-row">
                  {question.evidence.length > 0 && (
                    <button type="button" className="bw-link" aria-pressed={evidence?.number === question.number} onClick={() => setEvidence(evidence?.number === question.number ? null : { number: question.number, sentences: question.evidence })}>
                      Show where
                    </button>
                  )}
                  <button type="button" className="bw-link" disabled={takeOut.isPending} onClick={() => takeOut.mutate(question)}>{question.leftOut ? 'Put this question back' : 'Take this question out'}</button>
                </div>
              </li>
            ))}
          </ol>
        </section>
      </div>
      {takeOut.error && <Problem error={takeOut.error} />}
      {decide.error && <Problem error={decide.error} />}
      <div className="bw-row bw-decide">
        {story.status !== 'APPROVED' && <button type="button" className="bw-btn" disabled={decide.isPending} onClick={() => decide.mutate('APPROVED')}>Approve{then}</button>}
        {story.status !== 'LEFT_OUT' && <button type="button" className="bw-btn bw-btn--line" disabled={decide.isPending} onClick={() => decide.mutate('LEFT_OUT')}>Leave it out{then}</button>}
      </div>
    </>
  )
}
