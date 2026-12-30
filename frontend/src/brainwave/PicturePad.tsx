import { PICTURE_COUNT, PICTURES } from './pictures'

/** The nine pictures to tap. */
export function PicturePad({ disabled, onPick }: { disabled: boolean; onPick: (picture: string) => void }) {
  return (
    <div className="bw-pin">
      {PICTURES.map(([name, picture]) => (
        <button key={name} type="button" aria-label={name} disabled={disabled} onClick={() => onPick(name)}>{picture}</button>
      ))}
    </div>
  )
}

/** How many have been tapped, without showing which. */
export function PictureDots({ picked }: { picked: number }) {
  return (
    <div className="bw-pin__slots" role="img" aria-label={`${picked} of ${PICTURE_COUNT} picked`}>
      {Array.from({ length: PICTURE_COUNT }, (_, slot) => <i key={slot} className={slot < picked ? 'bw-pin__on' : ''} />)}
    </div>
  )
}
