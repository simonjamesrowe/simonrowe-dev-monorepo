import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useParams } from 'react-router-dom'

import { StoryText } from '../reading/StoryText'
import { plural } from '../text'
import type { CheckedQuestion, Family, ListedStory, StoryStatus, WholeStory } from '../types'
import { Loading, Problem } from '../ui'
import { FAMILY, useFamilyApi } from './family'

const STORIES = ['stories']
const BASE = '/grown-ups/stories'
const SAYS: Record<StoryStatus, string> = { WAITING: 'Being checked', APPROVED: 'In the game', LEFT_OUT: 'Left out' }

function useStories() {
  const api = useFamilyApi()
  return useQuery({ queryKey: STORIES, queryFn: api.stories })
}

export function Stories({ family }: { family: Family }) {
  const stories = useStories()
  if (stories.error && !stories.data) return <Problem error={stories.error} onRetry={() => void stories.refetch()} />
  if (!stories.data) return <Loading />
  const { data } = stories
  const list = (status: StoryStatus) => {
    const shown = data.filter((story) => story.status === status)
    return shown.length > 0 && (
      <section className="bw-panel">
        <h2 className="bw-h2">{SAYS[status]} ({shown.length})</h2>
        <ul className="bw-check">
          {shown.map((story) => (
            <li key={story.id} className="bw-row">
              <span className="bw-grow"><b>{story.title}</b> <span className="bw-chip">Years {story.band}</span><br /><span className="bw-soft">{story.about} {story.from}.</span></span>
              <Link className="bw-btn bw-btn--line" to={`${BASE}/${story.id}`} aria-label={`Open ${story.title}`}>Open</Link>
            </li>
          ))}
        </ul>
      </section>
    )
  }
  return (
    <>
      <h1 className="bw-h1">Stories</h1>
      <p className="bw-lead">
        Each story is checked before a child sees it, so there’s nothing you need to do. You can still read any of them, or leave one out. Each child gets three new ones a week, then old ones come round again with different questions.
      </p>
      {family.children.length > 0 && (
        <ul className="bw-note bw-supply">
          {family.children.map((child) => (
            <li key={child.id}>
              <b>{child.nickname}</b> has {child.storyWeeks === 0 ? 'less than a week' : plural(child.storyWeeks, 'week')} of new stories.
            </li>
          ))}
        </ul>
      )}
      <div className="bw-stack">
        {list('WAITING')}
        {list('LEFT_OUT')}
        {list('APPROVED')}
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

function Reading({ whole }: { whole: WholeStory }) {
  const { story, note, verse, paragraphs, questions } = whole
  const api = useFamilyApi()
  const client = useQueryClient()
  const [evidence, setEvidence] = useState<{ number: number; sentences: number[] } | null>(null)
  const keep = (changed: WholeStory) => {
    client.setQueryData(['story', story.id], changed)
    client.setQueryData<ListedStory[]>(STORIES, (held) => held?.map((each) => each.id === story.id ? changed.story : each))
    void client.invalidateQueries({ queryKey: FAMILY })
  }
  const decide = useMutation({
    mutationFn: (status: StoryStatus) => api.decideStory(story.id, status),
    onSuccess: keep,
  })
  const takeOut = useMutation({
    mutationFn: ({ number, leftOut }: CheckedQuestion) => api.takeOutQuestion(story.id, number, !leftOut),
    onSuccess: keep,
  })
  return (
    <>
      <p><Link to={BASE}>All stories</Link></p>
      <h1 className="bw-h1">{story.title}</h1>
      <p className="bw-lead">Years {story.band}. {story.from}. <span className={`bw-chip ${story.status === 'APPROVED' ? 'bw-chip--good' : story.status === 'WAITING' ? 'bw-chip--look' : ''}`}>{SAYS[story.status]}</span></p>
      {note && <p className="bw-note bw-supply">{note}</p>}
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
        {story.status !== 'APPROVED' && <button type="button" className="bw-btn" disabled={decide.isPending} onClick={() => decide.mutate('APPROVED')}>Put it in the game</button>}
        {story.status !== 'LEFT_OUT' && <button type="button" className="bw-btn bw-btn--line" disabled={decide.isPending} onClick={() => decide.mutate('LEFT_OUT')}>Leave it out</button>}
      </div>
    </>
  )
}
