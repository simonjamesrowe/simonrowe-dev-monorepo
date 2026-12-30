import { Link } from 'react-router-dom'

import { filmOf } from '../films/films'
import { useHome, useSkills, useStartSkills } from '../play'
import { plural } from '../text'
import type { Course, SkillItem } from '../types'
import { Loading, Problem } from '../ui'
import { COURSES } from './courses'

function heading(name: string, got: number, total: number): string {
  if (got === 0) return name
  return got === total ? 'Got every skill!' : `Got ${plural(got, 'skill')}. ${total - got} to go.`
}

export function SkillsPage({ course }: { course: Course }) {
  const skills = useSkills(course)
  const home = useHome()
  const start = useStartSkills(course)
  if (skills.error && !skills.data) return <Problem error={skills.error} onRetry={() => void skills.refetch()} />
  if (!skills.data) return <Loading />
  const { name, start: begin, lead, test, notepad } = COURSES[course]
  const { strands, got, total, testSize } = skills.data
  return (
    <>
      <div className="bw-duo bw-duo--maths">
        <section className={`bw-page bw-page--${course}`}>
          <h1 className="bw-h1">{heading(name, got, total)}</h1>
          <p className="bw-lead">{lead}</p>
          <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => start.mutate({})}>{begin}</button>
        </section>
        <section className="bw-page bw-page--test">
          <h2 className="bw-h2">{test}</h2>
          <p>{testSize} questions, one go each, and you see how you did at the end.</p>
          <div className="bw-row">
            <button type="button" className="bw-btn bw-btn--line" disabled={start.isPending} onClick={() => start.mutate({ kind: 'TEST' })}>Start the test</button>
            {home.data?.year === 6 && <Link to="/sats">Timed SATs papers</Link>}
          </div>
        </section>
      </div>
      {start.error && <Problem error={start.error} />}
      <section className="bw-panel">
        <h2 className="bw-h2">Or choose one skill</h2>
        <p className="bw-soft">Get four out of five right, over two days or more, and you’ve got it.{notepad && ' The pencil means you’ll need your notepad.'}</p>
        <div className="bw-strands">
          {strands.map((strand) => (
            <section key={strand.name}>
              <h3>{strand.name}</h3>
              <ul>
                {strand.skills.map((skill) => (
                  <li key={skill.key}>
                    <button type="button" disabled={start.isPending} onClick={() => start.mutate({ skill: skill.key })}>
                      <span className="bw-grow">{skill.name}{skill.notepad && <> <span role="img" aria-label="needs your notepad">✏️</span></>}</span>
                      <SkillState skill={skill} />
                    </button>
                    {filmOf(skill.key) && <Link className="bw-film-link" to={`/films/${skill.key}`} aria-label={`Watch a film about ${skill.name}`}>▶ Film</Link>}
                  </li>
                ))}
              </ul>
            </section>
          ))}
        </div>
      </section>
    </>
  )
}

export function SkillState({ skill: { state, started } }: { skill: SkillItem }) {
  if (state === 'SHINY') return <span className="bw-chip bw-chip--shiny">Shiny</span>
  if (state === 'GOT') return <span className="bw-chip bw-chip--good">Got it</span>
  return started ? <span className="bw-chip bw-chip--look">Started</span> : null
}
