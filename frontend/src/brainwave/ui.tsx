import type { ReactNode } from 'react'

import { trickyParts } from './spelling'
import type { LeagueRow, StickerState } from './types'

const FACES: Record<string, { back: string; art: ReactNode; eyes: [number, number, number]; nose?: number; eye?: string }> = {
  fox: {
    back: '#ffd2b0', eyes: [50, 38, 62], nose: 83,
    art: <><path d="M18 22 38 34 62 34 82 22 80 56 50 86 20 56Z" fill="#ea6a24" /><path d="M20 56 40 56 50 86ZM80 56 60 56 50 86Z" fill="#fff" /><path d="M24 29 34 36 25 45ZM76 29 66 36 75 45Z" fill="#5b2508" /></>,
  },
  owl: {
    back: '#cfd9ff', eyes: [47, 38, 62],
    art: <><path d="M24 20 36 28H64L76 20V62Q76 86 50 86T24 62Z" fill="#7a5a3c" /><circle cx="38" cy="47" r="14" fill="#fff" /><circle cx="62" cy="47" r="14" fill="#fff" /><path d="M50 52 56 61 50 68 44 61Z" fill="#ffb400" /><path d="M38 75Q50 83 62 75" stroke="#c7a37d" strokeWidth="4" fill="none" /></>,
  },
  hare: {
    back: '#ffe1ef', eyes: [55, 40, 60], nose: 67,
    art: <><rect x="31" y="6" width="13" height="44" rx="6.5" fill="#b58a63" /><rect x="56" y="6" width="13" height="44" rx="6.5" fill="#b58a63" /><rect x="35" y="13" width="5" height="28" rx="2.5" fill="#ffc6cf" /><rect x="60" y="13" width="5" height="28" rx="2.5" fill="#ffc6cf" /><circle cx="50" cy="60" r="27" fill="#b58a63" /><ellipse cx="50" cy="71" rx="13" ry="10" fill="#fff" /></>,
  },
  frog: {
    back: '#d8f3c4', eyes: [34, 32, 68],
    art: <><circle cx="32" cy="34" r="14" fill="#3f9d4b" /><circle cx="68" cy="34" r="14" fill="#3f9d4b" /><ellipse cx="50" cy="58" rx="35" ry="26" fill="#3f9d4b" /><circle cx="32" cy="34" r="9" fill="#fff" /><circle cx="68" cy="34" r="9" fill="#fff" /><path d="M29 62Q50 78 71 62" stroke="#14284b" strokeWidth="4" fill="none" strokeLinecap="round" /></>,
  },
  badger: {
    back: '#dfe6ea', eyes: [47, 36, 64], nose: 78, eye: '#fff',
    art: <><circle cx="25" cy="29" r="9" fill="#26303c" /><circle cx="75" cy="29" r="9" fill="#26303c" /><path d="M50 18Q82 20 80 52 72 86 50 86 28 86 20 52 18 20 50 18Z" fill="#fff" /><path d="M29 24Q45 20 44 34L43 62 27 64Q18 40 29 24ZM71 24Q55 20 56 34L57 62 73 64Q82 40 71 24Z" fill="#26303c" /></>,
  },
  robin: {
    back: '#d3efff', eyes: [43, 37, 63],
    art: <><circle cx="50" cy="52" r="33" fill="#8a6a4c" /><path d="M24 56Q50 26 76 56 74 85 50 85 26 85 24 56Z" fill="#e2482d" /><path d="M50 50 58 57 50 65 42 57Z" fill="#ffb400" /></>,
  },
}

/** A child's animal. Decoration: the name is always written beside it. */
export function Mascot({ name }: { name: string }) {
  const { back, art, eyes: [y, left, right], nose, eye = '#14284b' } = FACES[name] ?? FACES.fox
  return (
    <svg viewBox="0 0 100 100" aria-hidden="true" className="bw-mascot">
      <rect x="2" y="2" width="96" height="96" rx="20" fill={back} />
      {art}
      <circle cx={left} cy={y} r="4.6" fill={eye} />
      <circle cx={right} cy={y} r="4.6" fill={eye} />
      {nose && <ellipse cx="50" cy={nose} rx="5.5" ry="4" fill="#14284b" />}
    </svg>
  )
}

export function Tricky({ word, tricky }: { word: string; tricky: string | null }) {
  const [before, part, after] = trickyParts(word, tricky)
  return <>{before}{part && <u>{part}</u>}{after}</>
}

export function Sticker({ word, tricky, state, number, isNew = false }: {
  word: string; tricky: string | null; state: StickerState; number?: number; isNew?: boolean
}) {
  const shiny = state === 'SHINY'
  const longest = Math.max(5, ...word.split(/[ -]/).map((part) => part.length))
  return (
    <div className={`bw-sticker bw-sticker--${word.length % 4 + 1} ${shiny ? 'bw-sticker--shiny' : ''} ${isNew ? 'bw-sticker--new' : ''}`}>
      <div className="bw-sticker__in">
        {number !== undefined && <span className="bw-sticker__number">{number}</span>}
        <span className="bw-sticker__word" style={{ fontSize: `min(24px, ${(128 / longest).toFixed(1)}cqi)` }}>
          <Tricky word={word} tricky={tricky} />
        </span>
        {shiny && <span className="bw-sticker__tag">Shiny</span>}
      </div>
    </div>
  )
}

/** A space for a sticker not won yet. */
export function Need({ number, label = 'Need' }: { number: number; label?: string }) {
  return <div className="bw-need"><b>{number}</b><span>{label}</span></div>
}

export function Days({ count }: { count: number }) {
  return (
    <span className="bw-days" role="img" aria-label={`${count} of 7 days`}>
      {Array.from({ length: 7 }, (_, day) => <i key={day} className={day < count ? 'bw-days__on' : ''} />)}
    </span>
  )
}

export function LeagueTable({ rows, me }: { rows: LeagueRow[]; me: string }) {
  return (
    <table className="bw-league">
      <thead>
        <tr>
          <th scope="col" colSpan={2}>Place</th><th scope="col">Player</th>
          <th scope="col" className="bw-wide-only">Days played</th><th scope="col" className="bw-league__points">Points</th>
        </tr>
      </thead>
      <tbody>
        {rows.map((row) => (
          <tr key={row.childId} className={row.childId === me ? 'bw-league__me' : ''}>
            {/* Level points share a place. */}
            <td className="bw-league__place">{rows.findIndex((other) => other.points === row.points) + 1}</td>
            <td><Mascot name={row.mascot} /></td>
            <td><b>{row.nickname}</b><br /><span className="bw-soft">Year {row.year}</span></td>
            <td className="bw-wide-only"><Days count={row.days} /></td>
            <td className="bw-league__points">{row.points}</td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}

export type Result = 'first' | 'second' | 'missed' | 'done'

/** How far through a round they are, and how each one went. */
export function RoundProgress({ of, position, total, results }: {
  of: string; position: number; total: number; results: Record<number, Result>
}) {
  const look = (index: number) => results[index] ?? (index < position ? 'done' : index === position ? 'now' : null)
  return (
    <div className="bw-progress" role="img" aria-label={`${of} ${position + 1} of ${total}`}>
      {Array.from({ length: total }, (_, index) => <i key={index} className={look(index) ? `bw-progress__${look(index)}` : ''} />)}
    </div>
  )
}

export function Loading() {
  return <p className="bw-wait" role="status">Loading…</p>
}

export function Problem({ error, onRetry }: { error: Error; onRetry?: () => void }) {
  return (
    <div className="bw-note bw-note--try" role="alert">
      <p>{error.message}</p>
      {onRetry && <button type="button" className="bw-btn" onClick={onRetry}>Try again</button>}
    </div>
  )
}
