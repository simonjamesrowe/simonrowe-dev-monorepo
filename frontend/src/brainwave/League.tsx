import { useHome } from './play'
import { LeagueTable, Loading, Mascot, Problem } from './ui'

const weekOf = (day: string) =>
  new Date(`${day}T12:00:00Z`).toLocaleDateString('en-GB', { day: 'numeric', month: 'long' })

export function League() {
  const home = useHome()
  if (home.error && !home.data) return <Problem error={home.error} onRetry={() => void home.refetch()} />
  if (!home.data) return <Loading />
  const { league, winners, childId, week, best, today, dailyLimit } = home.data
  return (
    <>
      <h1 className="bw-h1">This week’s league</h1>
      <p className="bw-lead">Everyone plays words and maths for their own year. The table starts again on Monday.</p>
      <section className="bw-panel"><LeagueTable rows={league} me={childId} /></section>
      <div className="bw-duo">
        <section className="bw-page bw-page--spell">
          <h2 className="bw-h2">My best</h2>
          {best === 0
            ? <p>This is your first week. Next week you’ll have a score to beat.</p>
            : <p>Your best week is <b>{best}</b>. {week > best ? 'You’ve beaten it this week!' : `${best - week + 1} more points this week beats it.`}</p>}
          <p>{today >= dailyLimit ? `You’ve won all ${dailyLimit} points for today. New stickers still count.` : `${today} of ${dailyLimit} points won today.`}</p>
        </section>
        <section className="bw-panel">
          <h2 className="bw-h2">How points work</h2>
          <table className="bw-table">
            <tbody>
              <tr><td>Right first go</td><td><b>10</b></td></tr>
              <tr><td>Right after a second look</td><td><b>5</b></td></tr>
              <tr><td>Maths you work out in your notepad</td><td><b>double</b></td></tr>
              <tr><td>A sticker or a maths skill turns shiny</td><td><b>20</b></td></tr>
              <tr><td>Being fast</td><td><b>0</b></td></tr>
              <tr><td>Most you can win in a day</td><td><b>{dailyLimit}</b></td></tr>
            </tbody>
          </table>
        </section>
      </div>
      {winners.length > 0 && (
        <section className="bw-panel">
          <h2 className="bw-h2">Winners’ shelf</h2>
          <ul className="bw-shelf">
            {winners.map((winner) => (
              <li key={winner.week}>
                <span className="bw-shelf__faces">{winner.mascots.map((mascot, index) => <Mascot key={index} name={mascot} />)}</span>
                <b>{winner.nicknames.join(' and ')}</b>
                <span className="bw-soft">Week of {weekOf(winner.week)}, {winner.points} points</span>
              </li>
            ))}
          </ul>
        </section>
      )}
    </>
  )
}
