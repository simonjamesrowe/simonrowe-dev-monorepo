import { useReading, useStartReading } from '../play'
import type { Cover } from '../types'
import { Loading, Problem } from '../ui'

export function ReadingPage() {
  const reading = useReading()
  const start = useStartReading()
  if (reading.error && !reading.data) return <Problem error={reading.error} onRetry={() => void reading.refetch()} />
  if (!reading.data) return <Loading />
  const { next, fresh, read, finished } = reading.data
  if (!next) {
    return (
      <section className="bw-page bw-page--read">
        <h1 className="bw-h1">Stories are on their way</h1>
        <p className="bw-lead">They’re being checked, and the first will be here soon. Try some spelling or maths while you wait.</p>
      </section>
    )
  }
  const open = (story: string) => start.mutate({ story })
  const others = fresh.filter((cover) => cover.id !== next.id)
  return (
    <>
      <section className="bw-page bw-page--read bw-next">
        <div className="bw-next__words">
          <h1 className="bw-h1">{next.title}</h1>
          <p className="bw-lead">{next.about}</p>
          <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => open(next.id)}>
            {read.some((cover) => cover.id === next.id) ? 'Read it again' : 'Read this story'}
          </button>
          <p>Then four questions about it. They’re worth double points.</p>
        </div>
        <Book cover={next} />
      </section>
      {start.error && <Problem error={start.error} />}
      {others.length > 0 && (
        <section className="bw-panel">
          <h2 className="bw-h2">Also new this week</h2>
          <Books covers={others} busy={start.isPending} onOpen={open} />
        </section>
      )}
      {read.length > 0 && (
        <section className="bw-panel">
          <h2 className="bw-h2">{finished > 0 ? `Your bookshelf: ${finished} shiny` : 'Your bookshelf'}</h2>
          <p className="bw-soft">Every time you read one again you get different questions. Get them all and the book turns shiny.</p>
          <Books covers={read} busy={start.isPending} onOpen={open} started />
        </section>
      )}
    </>
  )
}

function Books({ covers, busy, started = false, onOpen }: {
  covers: Cover[]; busy: boolean; started?: boolean; onOpen: (story: string) => void
}) {
  return (
    <ul className="bw-books">
      {covers.map((cover) => (
        <li key={cover.id}>
          <button type="button" disabled={busy} title={cover.about} onClick={() => onOpen(cover.id)}>
            <Book cover={cover} />
            {started && <span>{cover.got === cover.questions ? 'Shiny' : `${cover.got} of ${cover.questions} questions`}</span>}
          </button>
        </li>
      ))}
    </ul>
  )
}

/** A cover made from the title. It keeps the same colour wherever it is shown. */
export function Book({ cover: { id, title, from, got, questions } }: { cover: Cover }) {
  const colour = [...id].reduce((total, letter) => total + letter.charCodeAt(0), 0) % 5 + 1
  const longest = Math.max(6, ...title.split(' ').map((word) => word.length))
  return (
    <span className={`bw-book bw-book--${colour} ${got === questions ? 'bw-book--shiny' : ''}`}>
      <span className="bw-book__title" style={{ fontSize: `min(17cqi, ${(105 / longest).toFixed(1)}cqi)` }}>{title}</span>
      <span className="bw-book__from">{from}</span>
    </span>
  )
}
