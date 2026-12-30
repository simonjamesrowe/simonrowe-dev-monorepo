import { lazy, Suspense, useCallback, useMemo, useState } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { Link, Navigate, NavLink, Route, Routes, useNavigate } from 'react-router-dom'

import { Album } from './Album'
import { createPlayApi } from './api'
import { Home } from './Home'
import { League } from './League'
import { Learn } from './Learn'
import { MathsPage } from './maths/MathsPage'
import { MathsRoundPage } from './maths/MathsRoundPage'
import { APP_NAME } from './name'
import { PlayContext, useHome, usePlay } from './play'
import { ReadingPage } from './reading/ReadingPage'
import { ReadingRoundPage } from './reading/ReadingRoundPage'
import { RoundPage } from './RoundPage'
import { childToken, laptopToken, setChildToken, setLaptopToken } from './session'
import { Loading, Mascot } from './ui'
import { WhoIsPlaying } from './WhoIsPlaying'

// Kept out of the children's bundle: it brings Auth0 with it, which no child screen needs.
const GrownUps = lazy(() => import('./grownups/GrownUps').then((module) => ({ default: module.GrownUps })))

export function App() {
  return (
    <Suspense fallback={<Loading />}>
      <Routes>
        <Route path="/grown-ups/*" element={<GrownUps />} />
        <Route path="*" element={<Play />} />
      </Routes>
    </Suspense>
  )
}

function Play() {
  const [laptop, setLaptop] = useState(laptopToken)
  const [child, setChild] = useState(childToken)
  const navigate = useNavigate()

  const chooseChild = useCallback((token: string | null) => {
    setChildToken(token)
    setChild(token)
    navigate('/')
  }, [navigate])
  const forgetLaptop = useCallback(() => {
    setLaptopToken(null)
    setLaptop(null)
  }, [])

  if (!laptop) return <NotSetUp />
  if (!child) return <WhoIsPlaying token={laptop} onRefused={forgetLaptop} onSignedIn={chooseChild} />
  return <Signed key={child} token={child} onLeave={() => chooseChild(null)} />
}

function NotSetUp() {
  return (
    <main className="bw-main bw-centre">
      <p className="bw-logo bw-logo--big">{APP_NAME}</p>
      <h1 className="bw-h1">This laptop isn’t set up yet</h1>
      <p className="bw-lead">A grown-up signs in once and sets it up. After that you just choose who’s playing.</p>
      <Link className="bw-btn" to="/grown-ups/settings">I’m a grown-up</Link>
    </main>
  )
}

/**
 * Everything one child sees. It is keyed on their token and holds its own query cache, so one
 * child's words and round can never be shown to the next.
 */
function Signed({ token, onLeave }: { token: string; onLeave: () => void }) {
  const api = useMemo(() => createPlayApi(token, onLeave), [token, onLeave])
  const [client] = useState(() => new QueryClient({
    defaultOptions: { queries: { retry: 1, refetchOnWindowFocus: false } },
  }))
  return (
    <QueryClientProvider client={client}>
      <PlayContext.Provider value={api}>
        <Shell onLeave={onLeave} />
      </PlayContext.Provider>
    </QueryClientProvider>
  )
}

function Shell({ onLeave }: { onLeave: () => void }) {
  const api = usePlay()
  const home = useHome()
  const leave = () => {
    // The token is dropped here whether or not the server hears about it.
    api.signOut().catch(() => undefined)
    onLeave()
  }
  return (
    <>
      <header className="bw-top">
        <Link to="/" className="bw-logo" aria-label={`${APP_NAME}, home`}>{APP_NAME}</Link>
        <nav aria-label="Main" className="bw-nav">
          <NavLink to="/" end>This week</NavLink>
          <NavLink to="/maths">Maths</NavLink>
          <NavLink to="/reading">Reading</NavLink>
          <NavLink to="/album">Album</NavLink>
          <NavLink to="/league">League</NavLink>
        </nav>
        {home.data && (
          <button type="button" className="bw-me" onClick={leave} aria-label={`${home.data.nickname}, change player`}>
            <span className="bw-me__points">{home.data.week} pts</span>
            <Mascot name={home.data.mascot} />
          </button>
        )}
      </header>
      <main className="bw-main">
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/words" element={<Learn />} />
          <Route path="/round" element={<RoundPage />} />
          <Route path="/maths" element={<MathsPage />} />
          <Route path="/maths/round" element={<MathsRoundPage />} />
          <Route path="/reading" element={<ReadingPage />} />
          <Route path="/reading/round" element={<ReadingRoundPage />} />
          <Route path="/album" element={<Album />} />
          <Route path="/league" element={<League />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>
    </>
  )
}
