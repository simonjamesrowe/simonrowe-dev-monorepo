import { Link, Navigate } from 'react-router-dom'

import { useHome, usePapers, useStartPaper, useStartRound } from '../play'
import { plural } from '../text'
import type { PaperKind, PaperLength, PaperResult, PapersOverview } from '../types'
import { Loading, Problem } from '../ui'

/** The week of the real ones. */
const FIRST = Date.UTC(2027, 4, 10)
const LAST = Date.UTC(2027, 4, 13)
const DAY = 24 * 60 * 60 * 1000

const ABOUT: Record<PaperKind, string> = {
  GRAMMAR: 'Word classes, sentences, punctuation and choosing the right word.',
  READING: 'Read each story, then answer questions about it. You can look back as often as you like.',
  ARITHMETIC: 'Straight sums, easiest first. You’ll need your notepad.',
  REASONING: 'Problems, shapes, measures and charts. You’ll need your notepad.',
}
const shortDate = (day: string) =>
  new Date(`${day}T12:00:00Z`).toLocaleDateString('en-GB', { day: 'numeric', month: 'short' })
const size = ({ questions, minutes }: PaperLength) => `${questions} questions, ${minutes} minutes`

export function SatsPage() {
  const home = useHome()
  const papers = usePapers()
  const error = home.error ?? papers.error
  if (home.data && home.data.year !== 6) return <Navigate to="/" replace />
  if (error && !(home.data && papers.data)) return <Problem error={error} onRetry={() => { void home.refetch(); void papers.refetch() }} />
  if (!home.data || !papers.data) return <Loading />
  return <Papers overview={papers.data} today={Date.now()} />
}

export function Papers({ overview: { papers, sitting, results }, today }: { overview: PapersOverview; today: number }) {
  const start = useStartPaper()
  const spelling = useStartRound()
  const away = Math.ceil((FIRST - today) / DAY)
  const problem = start.error ?? spelling.error
  const leave = (paper: { kind: PaperKind; full: boolean }) => {
    if (!sitting || window.confirm(`You’re part way through ${sitting}. Starting another one hands it in. Start anyway?`)) start.mutate(paper)
  }
  return (
    <>
      <section className="bw-page bw-page--sats">
        <h1 className="bw-h1">SATs practice</h1>
        <p className="bw-lead">
          {today < LAST + DAY && <><b>{away > 1 ? `${plural(away, 'day')} to go.` : 'It’s SATs week.'}</b> The real ones are on 10 to 13 May 2027. </>}
          These are timed like the real papers. Do a short one often, and a full one now and then.
        </p>
        {sitting && <div className="bw-row"><Link className="bw-btn" to="/sats/paper">Carry on with {sitting}</Link><span>The clock is still going.</span></div>}
        {problem && <Problem error={problem} />}
      </section>
      <div className="bw-papers">
        {papers.map(({ kind, title, small, full }) => (
          <section key={kind} className="bw-panel" aria-label={title}>
            <h2 className="bw-h2">{title}</h2>
            <p>{ABOUT[kind]}</p>
            <div className="bw-row">
              <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => leave({ kind, full: false })}>Short one</button>
              <span className="bw-soft">{size(small)}</span>
            </div>
            <div className="bw-row">
              <button type="button" className="bw-btn bw-btn--line" disabled={start.isPending} onClick={() => leave({ kind, full: true })}>Full paper</button>
              <span className="bw-soft">{size(full)}</span>
            </div>
          </section>
        ))}
        <section className="bw-panel" aria-label="Spelling">
          <h2 className="bw-h2">Spelling</h2>
          <p>Hear each word in a sentence and spell it. One go each, with no clock.</p>
          <div className="bw-row">
            <button type="button" className="bw-btn" disabled={spelling.isPending} onClick={() => spelling.mutate({ kind: 'TEST' })}>Start spelling</button>
            <span className="bw-soft">20 words</span>
          </div>
        </section>
      </div>
      <section className="bw-panel">
        <h2 className="bw-h2">How you’ve done</h2>
        {results.length === 0 ? <p className="bw-soft">Each one you finish will show here.</p> : <Results results={results} link />}
      </section>
      <p className="bw-soft bw-small">These questions are our own, not from real papers, and each is worth one mark. So a score here won’t match a real SATs score.</p>
    </>
  )
}

export function Results({ results, link = false }: { results: PaperResult[]; link?: boolean }) {
  return (
    <div className="bw-scroll">
      <table className="bw-table">
        <thead><tr><th scope="col">Paper</th><th scope="col">When</th><th scope="col">Right</th></tr></thead>
        <tbody>
          {results.map(({ id, title, full, right, total, day }) => (
            <tr key={id}>
              <td>{link ? <Link to={`/sats/paper/${id}`}>{title}</Link> : title} <span className="bw-soft">{full ? 'full' : 'short'}</span></td>
              <td className="bw-day">{shortDate(day)}</td><td><b>{right}</b> of {total}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
