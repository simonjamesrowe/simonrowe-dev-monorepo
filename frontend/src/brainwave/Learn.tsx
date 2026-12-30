import { useClips } from './player'
import { useHome, usePlay, useStartRound } from './play'
import { Loading, Problem, Tricky } from './ui'

/** Look, cover, write, check: the week's words to look at and hear before a round. */
export function Learn() {
  const api = usePlay()
  const home = useHome()
  const start = useStartRound()
  const play = useClips(api.clip)
  if (home.error && !home.data) return <Problem error={home.error} onRetry={() => void home.refetch()} />
  if (!home.data) return <Loading />
  return (
    <>
      <div className="bw-row">
        <h1 className="bw-h1 bw-h1--small bw-grow">Look, cover, write, check</h1>
        <button type="button" className="bw-btn" disabled={start.isPending} onClick={() => start.mutate({ focus: 'SCHOOL' })}>Start practising</button>
      </div>
      <p className="bw-lead">Choose a word to hear it. The underlined part is where people slip up.</p>
      {start.error && <Problem error={start.error} />}
      <div className="bw-learn">
        {home.data.words.map(({ text, tricky, clip, wordStartMs }) => clip
          ? (
            <button key={text} type="button" className="bw-panel" onClick={() => { play(clip, wordStartMs).catch(() => undefined) }}>
              <b><Tricky word={text} tricky={tricky} /></b><span aria-hidden="true">🔊</span>
            </button>
          )
          : <div key={text} className="bw-panel"><b><Tricky word={text} tricky={tricky} /></b></div>)}
      </div>
    </>
  )
}
