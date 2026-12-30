import { Link } from 'react-router-dom'

import { useHome } from './play'
import type { Subject } from './types'

const PLACES: Record<Subject, { to: string; label: string }> = {
  SPELLING: { to: '/', label: 'Do some spellings' },
  MATHS: { to: '/maths', label: 'Do some maths' },
  GRAMMAR: { to: '/grammar', label: 'Do some grammar' },
  READING: { to: '/reading', label: 'Read a story' },
}

/** At the end of a round, the other subject they have played least today, so none is left behind. */
export function NextUp({ after }: { after: Subject }) {
  const home = useHome()
  const next = home.data?.playNext.find((subject) => subject !== after)
  if (!next) return null
  return <Link className="bw-btn bw-btn--line" to={PLACES[next].to}>{PLACES[next].label}</Link>
}
