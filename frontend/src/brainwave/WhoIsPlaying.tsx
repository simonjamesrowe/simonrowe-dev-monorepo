import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'

import { BrainwaveError, createPlayApi } from './api'
import { APP_NAME } from './name'
import { PICTURE_COUNT, PICTURES } from './pictures'
import type { Who } from './types'
import { Loading, Mascot, Problem } from './ui'

/** Choosing who is playing, then their three secret pictures. */
export function WhoIsPlaying({ token, onRefused, onSignedIn }: {
  token: string; onRefused: () => void; onSignedIn: (token: string) => void
}) {
  const api = useMemo(() => createPlayApi(token, onRefused), [token, onRefused])
  const [children, setChildren] = useState<Who[] | null>(null)
  const [error, setError] = useState<Error | null>(null)
  const [attempt, setAttempt] = useState(0)
  const [child, setChild] = useState<Who | null>(null)
  const [picked, setPicked] = useState<string[]>([])
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    let gone = false
    setError(null)
    api.who().then((found) => { if (!gone) setChildren(found) }, (failed: Error) => { if (!gone) setError(failed) })
    return () => { gone = true }
  }, [api, attempt])

  const choose = (who: Who | null) => {
    setChild(who)
    setPicked([])
    setMessage('')
  }

  const pick = async (picture: string) => {
    if (!child || busy) return
    const next = [...picked, picture]
    setPicked(next)
    setMessage('')
    if (next.length < PICTURE_COUNT) return
    setBusy(true)
    try {
      onSignedIn((await api.signIn(child.childId, next)).token)
    } catch (failed) {
      setMessage(failed instanceof BrainwaveError ? failed.message : 'That didn’t send. Try again.')
      setPicked([])
      setBusy(false)
    }
  }

  if (error) return <main className="bw-main bw-centre"><Problem error={error} onRetry={() => setAttempt(attempt + 1)} /></main>
  if (!children) return <Loading />

  if (child) {
    return (
      <main className="bw-main bw-centre">
        <div className="bw-pin__who"><Mascot name={child.mascot} /></div>
        <h1 className="bw-h1 bw-h1--small">Pick your three secret pictures</h1>
        <div className="bw-pin__slots" role="img" aria-label={`${picked.length} of ${PICTURE_COUNT} picked`}>
          {Array.from({ length: PICTURE_COUNT }, (_, slot) => <i key={slot} className={slot < picked.length ? 'bw-pin__on' : ''} />)}
        </div>
        <p role="status" className="bw-pin__message">{message}</p>
        <div className="bw-pin">
          {PICTURES.map(([name, picture]) => (
            <button key={name} type="button" aria-label={name} disabled={busy} onClick={() => void pick(name)}>{picture}</button>
          ))}
        </div>
        <button type="button" className="bw-btn bw-btn--line" onClick={() => choose(null)}>Not {child.nickname}?</button>
      </main>
    )
  }

  return (
    <main className="bw-main bw-centre">
      <p className="bw-logo bw-logo--big">{APP_NAME}</p>
      <h1 className="bw-h1">{children.length ? 'Who’s playing?' : 'No players yet'}</h1>
      {children.length === 0 && <p className="bw-lead">A grown-up adds the children first.</p>}
      <div className="bw-who">
        {children.map((who) => (
          <button key={who.childId} type="button" onClick={() => choose(who)}><Mascot name={who.mascot} />{who.nickname}</button>
        ))}
      </div>
      <Link className="bw-btn bw-btn--line" to="/grown-ups">Grown-ups</Link>
    </main>
  )
}
