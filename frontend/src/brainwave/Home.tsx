import { Link } from 'react-router-dom'

import { filmOf } from './films/films'
import { useHome, useReading, useSkills, useStartReading, useStartRound, useStartSkills } from './play'
import { COURSES } from './skills/courses'
import { plural } from './text'
import type { Course, Home as HomeData, Topic } from './types'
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

  if (home.data.closed) return <Closed home={home.data} />
  const { words, suggestion, again, testSize, league, childId, topic, year } = home.data
  const left = words.filter((word) => !word.rightToday).length
  const go = (focus: HomeData['suggestion']) => start.mutate({ focus })
  return (
    <>
      {topic && <TopicCard topic={topic} />}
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

      <div className="bw-duo"><SkillsCard course="maths" /><SkillsCard course="grammar" /></div>
      <div className="bw-duo"><ReadingCard />{year === 6 && <SatsCard />}</div>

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

/** It is after the time a grown-up chose. What has been won can still be looked at. */
function Closed({ home: { league, childId, today } }: { home: HomeData }) {
  return (
    <>
      <section className="bw-page bw-page--test">
        <h1 className="bw-h1">That’s it for today</h1>
        <p className="bw-lead">{today > 0 ? `You got ${plural(today, 'point')} today.` : 'Come back tomorrow.'} You can still look at your album and the league.</p>
        <div className="bw-row"><Link className="bw-btn bw-btn--line" to="/album">Look at my album</Link></div>
      </section>
      <section className="bw-panel">
        <h2 className="bw-h2">This week’s league</h2>
        <LeagueTable rows={league} me={childId} />
      </section>
    </>
  )
}

/** What a grown-up asked for next. It goes once a whole round of it has been played. */
function TopicCard({ topic: { subject, key, name } }: { topic: Topic }) {
  const spelling = useStartRound()
  const maths = useStartSkills('maths')
  const grammar = useStartSkills('grammar')
  const film = subject === 'MATHS' && filmOf(key)
  const go = () => {
    if (subject === 'SPELLING') spelling.mutate({ pattern: key })
    else (subject === 'MATHS' ? maths : grammar).mutate({ skill: key })
  }
  const error = spelling.error ?? maths.error ?? grammar.error
  return (
    <section className="bw-page bw-page--topic">
      <div className="bw-row">
        <div className="bw-grow"><p>A grown-up picked this for you</p><h2 className="bw-h1 bw-h1--small">{subject === 'SPELLING' ? 'Spellings: ' : ''}{name}</h2></div>
        {film && <Link className="bw-btn bw-btn--line" to={`/films/${key}`}>Watch the film first</Link>}
        <button type="button" className="bw-btn" disabled={spelling.isPending || maths.isPending || grammar.isPending} onClick={go}>Start this one</button>
      </div>
      {error && <Problem error={error} />}
    </section>
  )
}

function SkillsCard({ course }: { course: Course }) {
  const { name, start: begin, notepad } = COURSES[course]
  const { data } = useSkills(course)
  const start = useStartSkills(course)
  return (
    <section className={`bw-page bw-page--${course}`}>
      <h2 className="bw-h2">{name}</h2>
      <p>
        Six questions, picked for you.{notepad && ' Have your notepad ready.'}
        {data && data.got > 0 && ` You’ve got ${data.got} of ${plural(data.total, 'skill')}.`}
      </p>
      <div className="bw-row">
        <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => start.mutate({})}>{begin}</button>
        <Link className="bw-btn bw-btn--line" to={`/${course}`} aria-label={`Choose what ${course} to practise`}>Choose what to practise</Link>
      </div>
      {start.error && <Problem error={start.error} />}
    </section>
  )
}

function SatsCard() {
  return (
    <section className="bw-page bw-page--sats">
      <h2 className="bw-h2">SATs practice</h2>
      <p>Timed papers in grammar, reading and maths. The short ones take 10 to 20 minutes.</p>
      <div className="bw-row"><Link className="bw-btn bw-btn--line" to="/sats">Choose a paper</Link></div>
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
