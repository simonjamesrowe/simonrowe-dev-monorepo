import { useEffect, useRef, useState } from 'react'

import { FilmArt } from './FilmArt'
import { progress, sceneAt, type Film } from './films'
import { LessonBoard, Pieces } from './LessonBoard'

const VOICES = import.meta.glob<string>('./voice/*.mp3', { eager: true, query: '?url', import: 'default' })
const clock = (seconds: number) => `${Math.floor(seconds / 60)}:${String(Math.floor(seconds % 60)).padStart(2, '0')}`

export function FilmPlayer({ film, onOver }: { film: Film; onOver?: () => void }) {
  const audio = useRef<HTMLAudioElement>(null)
  const [time, setTime] = useState(0)
  const [playing, setPlaying] = useState(false)
  const [silent, setSilent] = useState(false)
  const [still] = useState(() => window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false)
  const over = time >= film.length - 0.3

  // The picture is worked out from where the sound has got to, so pausing or skipping can never put them out of step.
  useEffect(() => {
    if (!playing) return
    let frame = requestAnimationFrame(function follow() {
      setTime(audio.current?.currentTime ?? 0)
      frame = requestAnimationFrame(follow)
    })
    return () => cancelAnimationFrame(frame)
  }, [playing])

  const play = (from?: number) => {
    const sound = audio.current
    if (!sound) return
    if (from !== undefined) sound.currentTime = from
    sound.play().catch(() => setSilent(true))
  }
  const move = (to: number) => {
    if (audio.current) audio.current.currentTime = to
    setTime(to)
  }
  const ended = () => {
    setPlaying(false)
    setTime(film.length)
    onOver?.()
  }
  return (
    <>
      <div className={`bw-film__screen ${film.lesson ? '' : 'bw-paper'}`}>
        {film.lesson ? <LessonBoard film={film} time={time} still={still} /> : <FilmArt film={film.key} on={progress(film, time, still)} />}
        {time === 0 && !playing && <button type="button" className="bw-film__start" autoFocus onClick={() => play(0)}><span aria-hidden="true">▶</span><span className="bw-hidden">Watch the film</span></button>}
      </div>
      <p className="bw-film__words">{film.scenes[sceneAt(film, time)]}</p>
      <div className="bw-row bw-film__controls">
        <button type="button" className="bw-btn bw-btn--line" onClick={() => playing ? audio.current?.pause() : play(over ? 0 : undefined)}>{playing ? 'Pause' : over ? 'Watch again' : 'Play'}</button>
        <input
          type="range" min="0" max={film.length} step="0.1" value={time} aria-label="Move through the film"
          aria-valuetext={`${clock(time)} of ${clock(film.length)}`} onChange={(event) => move(Number(event.target.value))}
        />
        <span className="bw-soft">{clock(time)} of {clock(film.length)}</span>
      </div>
      {silent && <p className="bw-note bw-note--try" role="alert">The sound won’t play on this laptop. Move the slider to go through it and read the words.</p>}
      <audio
        ref={audio} src={VOICES[`./voice/${film.key}.mp3`]} preload="auto"
        onPlay={() => setPlaying(true)} onPause={() => setPlaying(false)} onEnded={ended} onError={() => setSilent(true)}
      />
    </>
  )
}

/** The same thing in short, to read instead of watching or to look back at. */
export function InShort({ film: { lesson } }: { film: Film }) {
  if (!lesson) return null
  return (
    <section className="bw-panel bw-short">
      <div>
        <h2 className="bw-h2">In short</h2>
        <p>{lesson.rule}</p>
        <h2 className="bw-h2">How to spot it</h2>
        <p>{lesson.trick}</p>
      </div>
      <div>
        <h2 className="bw-h2">More examples</h2>
        <ul>{lesson.examples.map((pieces, index) => <li key={index}><Pieces pieces={pieces} /></li>)}</ul>
      </div>
    </section>
  )
}
