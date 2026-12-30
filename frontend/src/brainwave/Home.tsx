import { Link } from 'react-router-dom'

import { useHome, useMaths, useReading, useStartMaths, useStartReading, useStartRound } from './play'
import { plural } from './text'
import type { Home as HomeData } from './types'
import { LeagueTable, Loading, Need, Problem, Sticker } from './ui'

function heading({ words }: HomeData): string {
  const need = words.filter((word) => word.state === 'NEED').length
  if (words.length === 0) return 'Ready to play?'
  if (need > 0) return `Got ${words.length - need}. Need ${need}.`
  return words.every((word) => word.rightToday) ? 'Got the lot!' : 'Got them all. Still know them?'
}

export function Home() {
  const home = useHome()
  const start = useStartRound()
  if (home.error && !home.data) return <Problem error={home.error} onRetry={() => void home.refetch()} />
  if (!home.data) return <Loading />

  const { words, suggestion, again, testSize, league, childId } = home.data
  const left = words.filter((word) => !word.rightToday).length
  const go = (focus: HomeData['suggestion']) => start.mutate({ focus })
  return (
    <>
      <section className="bw-page bw-page--spell">
        <h1 className="bw-h1">{heading(home.data)}</h1>
        <p className="bw-lead">
          {words.length ? 'This week’s school words.' : 'There are no school words for this week yet. There’s plenty more to play.'}
        </p>
        {words.length > 0 && (
          <div className="bw-slots">
            {words.map((word, index) => word.state === 'NEED'
              ? <Need key={word.text} number={index + 1} />
              : <Sticker key={word.text} word={word.text} tricky={word.tricky} state={word.state} number={index + 1} />)}
          </div>
        )}
        <div className="bw-row">
          {left > 0
            ? <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => go('SCHOOL')}>Practise the {left} left today</button>
            : <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => go(suggestion)}>{suggestion === 'AGAIN' ? 'Go over old words' : 'Give me new words'}</button>}
          {words.length > 0 && <Link className="bw-btn bw-btn--line" to="/words">Look at the words first</Link>}
        </div>
        {start.error && <Problem error={start.error} />}
      </section>

      <div className="bw-duo"><MathsCard /><ReadingCard /></div>

      <div className="bw-trio">
        <section className="bw-page bw-page--new">
          <h2 className="bw-h2">New words</h2>
          <p>Words you haven’t met. They never run out, and each one is a new sticker.</p>
          <button type="button" className="bw-btn bw-btn--line" disabled={start.isPending} onClick={() => go('NEW')}>Play new words</button>
        </section>
        <section className="bw-page bw-page--again">
          <h2 className="bw-h2">Keep them sharp</h2>
          <p>{again ? `${plural(again, 'word is', 'words are')} ready to go over. This is how stickers turn shiny.` : 'Nothing is due today, but you can go over old words any time.'}</p>
          <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => go('AGAIN')}>Go over old words</button>
        </section>
        <section className="bw-page bw-page--test">
          <h2 className="bw-h2">Practice test</h2>
          <p>{testSize} words, one go each, and you see how you did at the end. Just like the real one.</p>
          <button type="button" className="bw-btn bw-btn--line" disabled={start.isPending} onClick={() => start.mutate({ kind: 'TEST' })}>Start the test</button>
        </section>
      </div>

      <section className="bw-panel">
        <div className="bw-row"><h2 className="bw-h2 bw-grow">This week’s league</h2><Link className="bw-btn bw-btn--line" to="/league">See the league</Link></div>
        <LeagueTable rows={league.slice(0, 3)} me={childId} />
      </section>
    </>
  )
}

function MathsCard() {
  const maths = useMaths()
  const start = useStartMaths()
  return (
    <section className="bw-page bw-page--maths">
      <h2 className="bw-h2">Maths</h2>
      <p>
        Six questions, picked for you. Have your notepad ready.
        {maths.data && maths.data.got > 0 && ` You’ve got ${maths.data.got} of ${plural(maths.data.total, 'skill')}.`}
      </p>
      <div className="bw-row">
        <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => start.mutate({})}>Start maths</button>
        <Link className="bw-btn bw-btn--line" to="/maths">Choose what to practise</Link>
      </div>
      {start.error && <Problem error={start.error} />}
    </section>
  )
}

/** Gone when there is nothing to read yet, so that no child is offered a story they can't open. */
function ReadingCard() {
  const reading = useReading()
  const start = useStartReading()
  const next = reading.data?.next
  if (!next) return null
  return (
    <section className="bw-page bw-page--read">
      <h2 className="bw-h2">Reading</h2>
      <p><b>{next.title}</b><br />{next.about}</p>
      <div className="bw-row">
        <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => start.mutate({ story: next.id })}>Read this story</button>
        <Link className="bw-btn bw-btn--line" to="/reading">All your stories</Link>
      </div>
      {start.error && <Problem error={start.error} />}
    </section>
  )
}
