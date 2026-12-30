import { useHome, useMaths, useStartMaths } from '../play'
import { plural } from '../text'
import type { MathsSkill } from '../types'
import { Loading, Problem } from '../ui'

function heading(got: number, total: number): string {
  if (got === 0) return 'Maths'
  return got === total ? 'Got every skill!' : `Got ${plural(got, 'skill')}. ${total - got} to go.`
}

export function MathsPage() {
  const maths = useMaths()
  const home = useHome()
  const start = useStartMaths()
  if (maths.error && !maths.data) return <Problem error={maths.error} onRetry={() => void maths.refetch()} />
  if (!maths.data) return <Loading />
  const { strands, got, total, testSize } = maths.data
  return (
    <>
      <div className="bw-duo bw-duo--maths">
        <section className="bw-page bw-page--maths">
          <h1 className="bw-h1">{heading(got, total)}</h1>
          <p className="bw-lead">Six questions, picked for you. Some you do in your head, and some you work out in your notepad.</p>
          <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => start.mutate({})}>Start maths</button>
        </section>
        <section className="bw-page bw-page--test">
          <h2 className="bw-h2">Arithmetic test</h2>
          <p>
            {testSize} questions, one go each, and you see how you did at the end.
            {home.data?.year === 6 && ' It’s practice for Paper 1 of your SATs.'}
          </p>
          <button type="button" className="bw-btn bw-btn--line" disabled={start.isPending} onClick={() => start.mutate({ kind: 'TEST' })}>Start the test</button>
        </section>
      </div>
      {start.error && <Problem error={start.error} />}
      <section className="bw-panel">
        <h2 className="bw-h2">Or choose one skill</h2>
        <p className="bw-soft">Get four out of five right, over two days or more, and you’ve got it. The pencil means you’ll need your notepad.</p>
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

export function SkillState({ skill: { state, started } }: { skill: MathsSkill }) {
  if (state === 'SHINY') return <span className="bw-chip bw-chip--shiny">Shiny</span>
  if (state === 'GOT') return <span className="bw-chip bw-chip--good">Got it</span>
  return started ? <span className="bw-chip bw-chip--look">Started</span> : null
}
