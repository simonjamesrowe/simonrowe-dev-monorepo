import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'

import { BrainwaveError, createPlayApi } from './api'
import { ChoosePictures } from './ChoosePictures'
import { APP_NAME } from './name'
import { PicturePad, PictureDots } from './PicturePad'
import { PICTURE_COUNT } from './pictures'
import type { Player } from './types'
import { Loading, Mascot, Problem } from './ui'

/** Choosing who is playing, then their three secret pictures, or choosing those the first time. */
export function WhoIsPlaying({ token, onRefused, onSignedIn }: {
  token: string; onRefused: () => void; onSignedIn: (token: string) => void
}) {
  const api = useMemo(() => createPlayApi(token, onRefused), [token, onRefused])
  const [children, setChildren] = useState<Player[] | null>(null)
  const [error, setError] = useState<Error | null>(null)
  const [attempt, setAttempt] = useState(0)
  const [childId, setChildId] = useState<string | null>(null)
  const [message, setMessage] = useState('')

  useEffect(() => {
    let gone = false
    setError(null)
    api.who().then((found) => { if (!gone) setChildren(found) }, (failed: Error) => { if (!gone) setError(failed) })
    return () => { gone = true }
  }, [api, attempt])

  /** Sends three pictures. False when they were not accepted, and the reason is on screen. */
  const send = useCallback(async (sent: Promise<{ token: string }>) => {
    try {
      onSignedIn((await sent).token)
      return true
    } catch (failed) {
      setMessage(failed instanceof BrainwaveError ? failed.message : 'That didn’t send. Try again.')
      // A grown-up, or another laptop, has changed whether this child still has to choose.
      if (failed instanceof BrainwaveError && failed.status === 409) setAttempt((tried) => tried + 1)
      return false
    }
  }, [onSignedIn])

  const choose = (id: string | null) => {
    setChildId(id)
    setMessage('')
  }

  if (error) return <main className="bw-main bw-centre"><Problem error={error} onRetry={() => setAttempt(attempt + 1)} /></main>
  if (!children) return <Loading />

  const child = children.find((who) => who.childId === childId)
  if (child) {
    return (
      <main className="bw-main bw-centre">
        <div className="bw-pin__who"><Mascot name={child.mascot} /></div>
        {child.choosing
          ? <ChoosePictures message={message} onMessage={setMessage} onChosen={(pictures) => send(api.choosePictures(child.childId, pictures))} />
          : <SignIn message={message} onMessage={setMessage} onPicked={(pictures) => send(api.signIn(child.childId, pictures))} />}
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
          <button key={who.childId} type="button" onClick={() => choose(who.childId)}><Mascot name={who.mascot} />{who.nickname}</button>
        ))}
      </div>
      <Link className="bw-btn bw-btn--line" to="/grown-ups">Grown-ups</Link>
    </main>
  )
}

function SignIn({ message, onMessage, onPicked }: {
  message: string; onMessage: (message: string) => void; onPicked: (pictures: string[]) => Promise<boolean>
}) {
  const [picked, setPicked] = useState<string[]>([])
  const pick = async (picture: string) => {
    const next = [...picked, picture]
    setPicked(next)
    onMessage('')
    if (next.length === PICTURE_COUNT && !await onPicked(next)) setPicked([])
  }
  return (
    <>
      <h1 className="bw-h1 bw-h1--small">Tap your three secret pictures</h1>
      <p className="bw-lead">In the same order as always. Forgotten them? Ask a grown-up.</p>
      <PictureDots picked={picked.length} />
      <p role="status" className="bw-pin__message">{message}</p>
      <PicturePad disabled={picked.length === PICTURE_COUNT} onPick={(picture) => void pick(picture)} />
    </>
  )
}
