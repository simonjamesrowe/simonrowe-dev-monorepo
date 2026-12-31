import { useRef } from 'react'
import { Link, Navigate, useParams } from 'react-router-dom'

import { useStartSkills } from '../play'
import { Problem } from '../ui'
import { FilmPlayer, InShort } from './FilmPlayer'
import { filmOf, type Film } from './films'

export function FilmPage() {
  const { key } = useParams()
  const film = filmOf(key)
  return film ? <Watch key={film.key} film={film} /> : <Navigate to="/" replace />
}

function Watch({ film }: { film: Film }) {
  const next = useRef<HTMLButtonElement>(null)
  const start = useStartSkills(film.course)
  return (
    <div className="bw-film">
      <h1 className="bw-h1 bw-h1--small">{film.title}</h1>
      <FilmPlayer film={film} onOver={() => next.current?.focus()} />
      {start.error && <Problem error={start.error} />}
      <div className="bw-row bw-row--middle">
        <button ref={next} type="button" className="bw-btn" disabled={start.isPending} onClick={() => start.mutate({ skill: film.key })}>Now you try</button>
        <Link className="bw-btn bw-btn--line" to={`/${film.course}`}>All the skills</Link>
      </div>
      <InShort film={film} />
    </div>
  )
}
