import { Link, Navigate, useParams } from 'react-router-dom'

import { FilmPlayer, InShort } from '../films/FilmPlayer'
import { filmOf } from '../films/films'

/** The film a child sees about a skill, for a grown-up who wants to help with it. */
export function FilmForGrownUps() {
  const film = filmOf(useParams().key)
  if (!film) return <Navigate to="/grown-ups/curriculum" replace />
  return (
    <div className="bw-film">
      <h1 className="bw-h1">{film.title}</h1>
      <FilmPlayer film={film} />
      <InShort film={film} />
      <Link to="/grown-ups/curriculum">Back to the curriculum</Link>
    </div>
  )
}
