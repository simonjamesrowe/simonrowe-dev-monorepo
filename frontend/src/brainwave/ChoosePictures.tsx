import { useState } from 'react'

import { PictureDots, PicturePad } from './PicturePad'
import { PICTURE_COUNT, PICTURES } from './pictures'

/**
 * A child's first time: they choose three pictures, seeing them, then tap them again without
 * seeing them, so nobody ends up with pictures they cannot remember.
 */
export function ChoosePictures({ message, onMessage, onChosen }: {
  message: string; onMessage: (message: string) => void; onChosen: (pictures: string[]) => Promise<boolean>
}) {
  const [chosen, setChosen] = useState<string[]>([])
  const [again, setAgain] = useState<string[] | null>(null)

  const startOver = (why = '') => {
    setChosen([])
    setAgain(null)
    onMessage(why)
  }

  const repeat = async (picture: string) => {
    const next = [...again!, picture]
    setAgain(next)
    onMessage('')
    if (next.length < PICTURE_COUNT) return
    if (next.join() !== chosen.join()) {
      startOver('Those weren’t the same three. Choose again.')
    } else if (!await onChosen(next)) {
      setAgain([])
    }
  }

  if (again) {
    return (
      <>
        <h1 className="bw-h1 bw-h1--small">Now tap them again</h1>
        <p className="bw-lead">The same three, in the same order.</p>
        <PictureDots picked={again.length} />
        <p role="status" className="bw-pin__message">{message}</p>
        <PicturePad disabled={again.length === PICTURE_COUNT} onPick={(picture) => void repeat(picture)} />
        <button type="button" className="bw-link" disabled={again.length === PICTURE_COUNT} onClick={() => startOver()}>Choose different ones</button>
      </>
    )
  }

  const full = chosen.length === PICTURE_COUNT
  return (
    <>
      <h1 className="bw-h1 bw-h1--small">Choose three secret pictures</h1>
      <p className="bw-lead">You’ll tap them every time you play, in the same order. Keep them secret!</p>
      <div className="bw-pin__chosen" role="img" aria-label={chosen.length ? `Chosen: ${chosen.join(', ')}` : 'None chosen yet'}>
        {Array.from({ length: PICTURE_COUNT }, (_, slot) => (
          <span key={slot} className={slot < chosen.length ? 'bw-pin__in' : ''}>{PICTURES.find(([name]) => name === chosen[slot])?.[1]}</span>
        ))}
      </div>
      <p role="status" className="bw-pin__message">{full ? 'Can you remember those?' : message}</p>
      {full
        ? (
          <div className="bw-row bw-row--middle">
            <button type="button" className="bw-btn" autoFocus onClick={() => setAgain([])}>Yes, I’ll remember</button>
            <button type="button" className="bw-btn bw-btn--line" onClick={() => startOver()}>Choose different ones</button>
          </div>
        )
        : <PicturePad disabled={false} onPick={(picture) => { onMessage(''); setChosen([...chosen, picture]) }} />}
    </>
  )
}
