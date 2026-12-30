import { Fragment, type CSSProperties } from 'react'

import { saidAt, sceneAt, type Film } from './films'
import type { Mark, Picture, Piece, Row } from './lessonText'

const FADE = 0.35
const MOVES = 1.6
const how = (values: Record<string, number>) => values as CSSProperties
const smooth = (part: number) => part * part * (3 - 2 * part)

/** Where a picture has got to in its little movement, from 0 to 1. */
const ACTS: Record<string, (part: number) => string> = {
  run: (part) => `translate(${(1 - smooth(part)) * 2.4}em, ${-Math.abs(Math.sin(part * Math.PI * 5)) * 0.12}em)`,
  jump: (part) => `translateY(${-Math.abs(Math.sin(part * Math.PI * 2)) * 0.45}em)`,
  bob: (part) => `translateY(${-Math.abs(Math.sin(part * Math.PI * 3)) * 0.14}em)`,
  shake: (part) => `rotate(${Math.sin(part * Math.PI * 6) * 14 * (1 - part)}deg)`,
}

/** What is written on the board at a moment of a grammar film. */
export function LessonBoard({ film, time, still }: { film: Film; time: number; still: boolean }) {
  const boards = film.lesson?.boards ?? []
  const scene = sceneAt(film, time)
  const board = boards.filter((each) => each.from <= scene).pop()
  const since = (mark: Mark, takes: number) => {
    const part = Math.min(1, Math.max(0, (time - saidAt(film, mark)) / takes))
    // Someone who has asked for less movement sees each change happen at once.
    return still ? Number(part > 0) : part
  }
  const on = (mark: Mark) => smooth(since(mark, FADE))
  return (
    <div className="bw-board" aria-hidden="true">
      {board?.rows.map((row, index) => <Line key={`${board.from}-${index}`} row={row} on={on} since={since} />)}
    </div>
  )
}

const LOOKS: Record<Row['look'], string> = { '-': '', '#': 'bw-board__big', '~': 'bw-board__small', '✓': 'bw-board__right', '✗': 'bw-board__wrong', '::': 'bw-board__pictures' }

function Line({ row, on, since }: { row: Row; on: (mark: Mark) => number; since: (mark: Mark, takes: number) => number }) {
  return (
    <div className={`bw-board__row ${LOOKS[row.look]}`} style={{ opacity: on(row.at) }}>
      {row.pictures.map((picture, index) => <Shown key={index} picture={picture} show={picture.text ? on(picture.at) : 1} moved={since(picture.at, MOVES)} />)}
      {row.look !== '::' && <span><Pieces pieces={row.pieces} on={on} /></span>}
    </div>
  )
}

function Shown({ picture: { emoji, act, by, text }, show, moved }: { picture: Picture; show: number; moved: number }) {
  return (
    <span className="bw-board__picture" style={{ opacity: show }}>
      {by
        ? <span className={`bw-board__by bw-board__by--${act}`}><i>{emoji}</i><b>{by}</b></span>
        : <span className="bw-board__emoji" style={{ transform: ACTS[act]?.(moved) }}>{emoji}</span>}
      {text && <span className="bw-board__caption">{text}</span>}
    </span>
  )
}

const KINDS: Record<Piece['kind'], string> = { '': '', v: 'verb', n: 'noun', a: 'adjective', d: 'adverb', x: 'out', '+': 'in', '~': 'away', _: 'gap' }

/**
 * What belongs to one word or runs straight on from it, so that a line never breaks before a comma
 * or in the middle of a word that is marked in parts.
 */
function together(pieces: Piece[]): Piece[][] {
  const groups: Piece[][] = [[]]
  for (const piece of pieces) {
    if (piece.kind) groups[groups.length - 1].push(piece)
    else {
      for (const text of piece.text.split(/( +)/).filter(Boolean)) {
        if (text.startsWith(' ')) groups.push([])
        else groups[groups.length - 1].push({ ...piece, text })
      }
    }
  }
  return groups
}

/** Whether a mark is only part of a word, or a comma or quotation mark next to one. */
const inWord = (group: Piece[], index: number) => /\p{L}$/u.test(group[index - 1]?.text ?? '') || /^\p{L}/u.test(group[index + 1]?.text ?? '')

/** A sentence with its marked words. With no `on`, everything has already happened. */
export function Pieces({ pieces, on = () => 1 }: { pieces: Piece[]; on?: (mark: Mark) => number }) {
  return together(pieces).map((group, word) => (
    <Fragment key={word}>
      {word > 0 && ' '}
      <span className="bw-together">
        {group.map(({ kind, text, label, at }, index) => kind
          ? (
            <span key={index} className={`bw-mark bw-mark--${KINDS[kind]} ${label ? 'bw-mark--named' : ''} ${inWord(group, index) ? 'bw-mark--part' : ''} ${text.length > 24 ? 'bw-mark--long' : ''}`} style={how({ '--on': on(at) })}>
              <span>{text}</span>{label && <small>{label}</small>}
            </span>
          )
          : <Fragment key={index}>{text}</Fragment>)}
      </span>
    </Fragment>
  ))
}
