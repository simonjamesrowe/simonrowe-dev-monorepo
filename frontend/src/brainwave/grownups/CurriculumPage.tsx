import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'

import { filmOf } from '../films/films'
import type { Curriculum, Family, FamilyChild, SkillsOverview, Subject, Topic } from '../types'
import { Loading, Problem } from '../ui'
import { useChildTabs, useFamilyApi, useFamilyChange } from './family'

/** Everything the curriculum covers in a child's years, what they have met of it, and what to do next. */
export function CurriculumPage({ family }: { family: Family }) {
  const api = useFamilyApi()
  const { child, tabs } = useChildTabs(family.children)
  const curriculum = useQuery({ queryKey: ['curriculum', child.id], queryFn: () => api.curriculum(child.id), refetchOnMount: 'always' })
  return (
    <>
      <div className="bw-row"><h1 className="bw-h1 bw-grow">What {child.nickname} has covered</h1>{tabs}</div>
      {curriculum.data
        ? <Covered key={child.id} child={child} curriculum={curriculum.data} />
        : curriculum.error ? <Problem error={curriculum.error} onRetry={() => void curriculum.refetch()} /> : <Loading />}
    </>
  )
}

const YEARS = (year: number) => year < 5 ? 'Years 3 and 4' : 'Years 5 and 6'

function Covered({ child, curriculum: { spelling, maths, grammar, reading } }: { child: FamilyChild; curriculum: Curriculum }) {
  const choose = useFamilyChange((api, topic: Pick<Topic, 'subject' | 'key'> | null) => api.setTopic(child.id, topic))
  const { topic } = child
  const line = (subject: Subject, key: string, name: string, how: ReactNode) => {
    const chosen = topic?.subject === subject && topic.key === key
    return (
      <li key={key}>
        <span className="bw-grow">{name}</span>
        {filmOf(key) && <Link className="bw-film-link" to={`/grown-ups/films/${key}`} aria-label={`Watch a film about ${name}`}>▶ Film</Link>}
        {how}
        {chosen ? <span className="bw-chip bw-chip--look">Next</span> : (
          <button type="button" className="bw-link" disabled={choose.isPending} aria-label={`Set ${name} as next`} onClick={() => choose.mutate({ subject, key })}>Set as next</button>
        )}
      </li>
    )
  }
  const skills = (subject: Subject, name: string, { strands, got, total }: SkillsOverview) => (
    <section className="bw-panel">
      <h2 className="bw-h2">{name} <span className="bw-soft">{got} of {total} known</span></h2>
      <div className="bw-map">
        {strands.map((strand) => (
          <section key={strand.name}>
            <h3>{strand.name}</h3>
            <ul>
              {strand.skills.map((skill) => line(subject, skill.key, skill.name, <Known state={skill.state} started={skill.started} />))}
            </ul>
          </section>
        ))}
      </div>
    </section>
  )
  return (
    <>
      <p className="bw-lead">Everything here is from the National Curriculum for {YEARS(child.year)}. Set one thing as next, and it’s the first thing {child.nickname} sees until they’ve played a round of it. The films are the ones they see, if you’d like a reminder of what something is.</p>
      <div className="bw-note bw-map__next" role="status">
        {topic
          ? <div className="bw-row"><span className="bw-grow">Next for {child.nickname}: <b>{topic.name}</b></span><button type="button" className="bw-btn bw-btn--line" disabled={choose.isPending} onClick={() => choose.mutate(null)}>Let the game choose</button></div>
          : <p>The game is choosing what comes next.</p>}
      </div>
      {choose.error && <Problem error={choose.error} />}
      <div className="bw-stack">
        {skills('MATHS', 'Maths', maths)}
        {skills('GRAMMAR', 'Grammar and punctuation', grammar)}
        <section className="bw-panel">
          <h2 className="bw-h2">Spelling patterns</h2>
          <p className="bw-soft">Words of each kind they have met, and how many they know. This week’s school words still come first.</p>
          <div className="bw-map">
            <ul>{spelling.map(({ key, name, met, got }) => line('SPELLING', key, name, <span className="bw-soft bw-day">{met ? `${got} of ${met}` : 'Not met yet'}</span>))}</ul>
          </div>
        </section>
        <section className="bw-panel">
          <h2 className="bw-h2">Reading</h2>
          <p className="bw-soft">Every story asks several of these, so there’s nothing to choose.</p>
          <div className="bw-map">
            <ul>{reading.map(({ name, asked, right }) => <li key={name}><span className="bw-grow">{name}</span><span className="bw-soft">{asked ? `${right} of ${asked} right first go` : 'Not met yet'}</span></li>)}</ul>
          </div>
        </section>
      </div>
    </>
  )
}

function Known({ state, started }: Pick<SkillsOverview['strands'][number]['skills'][number], 'state' | 'started'>) {
  if (state !== 'NEED') return <span className="bw-chip bw-chip--good">Known</span>
  return started ? <span className="bw-chip">Started</span> : <span className="bw-soft">Not met yet</span>
}
