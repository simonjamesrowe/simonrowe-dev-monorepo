import { lazy, Suspense, useCallback, useMemo, useState } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { Link, Navigate, NavLink, Route, Routes, useNavigate } from 'react-router-dom'

import { Album } from './Album'
import { createPlayApi, tryAgain } from './api'
import { FilmPage } from './films/FilmPage'
import { Home } from './Home'
import { League } from './League'
import { Learn } from './Learn'
import { APP_NAME } from './name'
import { PlayContext, useHome, usePlay } from './play'
import { PraisePopup } from './PraisePopup'
import { ReadingPage } from './reading/ReadingPage'
import { ReadingRoundPage } from './reading/ReadingRoundPage'
import { RoundPage } from './RoundPage'
import { PaperPage } from './sats/PaperPage'
import { SatsPage } from './sats/SatsPage'
import { childToken, laptopToken, setChildToken, setLaptopToken } from './session'
import { SkillRoundPage } from './skills/SkillRoundPage'
import { SkillsPage } from './skills/SkillsPage'
import { setSoundsOn, soundsOn } from './sounds'
import { Loading, Mascot } from './ui'
import { WhoIsPlaying } from './WhoIsPlaying'

const Guide = lazy(() => import('./Guide').then((module) => ({ default: module.GuidePage })))
// Kept out of the children's bundle: it brings Auth0 with it, which no child screen needs.
const GrownUps = lazy(() => import('./grownups/GrownUps').then((module) => ({ default: module.GrownUps })))

export function App() {
  return (
    <Suspense fallback={<Loading />}>
      <Routes>
        <Route path="/guide" element={<Guide />} />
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

  const chooseChild = useCallback((token: string | null, to = '/') => {
    setChildToken(token)
    setChild(token)
    navigate(to)
  }, [navigate])
  const leave = useCallback((to?: string) => chooseChild(null, to), [chooseChild])
  const forgetLaptop = useCallback(() => {
    setLaptopToken(null)
    setLaptop(null)
  }, [])

  // First, because a grown-up trying the game as a child need not have set this laptop up.
  if (child) return <Signed key={child} token={child} onLeave={leave} />
  if (!laptop) return <NotSetUp />
  return <WhoIsPlaying token={laptop} onRefused={forgetLaptop} onSignedIn={chooseChild} />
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
function Signed({ token, onLeave }: { token: string; onLeave: (to?: string) => void }) {
  const api = useMemo(() => createPlayApi(token, () => onLeave()), [token, onLeave])
  const [client] = useState(() => new QueryClient({
    defaultOptions: { queries: { retry: tryAgain, refetchOnWindowFocus: false } },
  }))
  return (
    <QueryClientProvider client={client}>
      <PlayContext.Provider value={api}>
        <Shell onLeave={onLeave} />
      </PlayContext.Provider>
    </QueryClientProvider>
  )
}

/** The tunes for right and wrong only: a spelling still has to be heard. Remembered on this laptop. */
function Sounds() {
  const [on, setOn] = useState(soundsOn)
  const change = () => {
    setSoundsOn(!on)
    setOn(!on)
  }
  const label = on ? 'Turn the tunes off' : 'Turn the tunes on'
  return <button type="button" className="bw-tunes" aria-label={label} title={label} onClick={change}><span aria-hidden="true">{on ? '🔔' : '🔕'}</span></button>
}

function Shell({ onLeave }: { onLeave: (to?: string) => void }) {
  const api = usePlay()
  const home = useHome()
  const { trying, year } = home.data ?? {}
  const stopTrying = async () => {
    // Waited for, because this is what throws the copy away.
    await api.signOut().catch(() => undefined)
    onLeave('/grown-ups')
  }
  const leave = () => {
    // The token is dropped here whether or not the server hears about it.
    api.signOut().catch(() => undefined)
    onLeave()
  }
  return (
    <>
      {trying && home.data && (
        <div className="bw-trying" role="status">
          <span>You’re trying this as {home.data.nickname}. Nothing you do here counts.</span>
          <button type="button" className="bw-btn bw-btn--line" onClick={() => void stopTrying()}>Finish</button>
        </div>
      )}
      <header className="bw-top">
        <Link to="/" className="bw-logo" aria-label={`${APP_NAME}, home`}>{APP_NAME}</Link>
        <nav aria-label="Main" className="bw-nav">
          <NavLink to="/" end>This week</NavLink>
          <NavLink to="/maths">Maths</NavLink>
          <NavLink to="/grammar">Grammar</NavLink>
          <NavLink to="/reading">Reading</NavLink>
          {year === 6 && <NavLink to="/sats">SATs</NavLink>}
          <NavLink to="/album">Album</NavLink>
          <NavLink to="/league">League</NavLink>
        </nav>
        <Sounds />
        {home.data && !trying && (
          <button type="button" className="bw-me" onClick={leave} aria-label={`${home.data.nickname}, change player`}>
            <span className="bw-me__points">{home.data.week} pts</span>
            <Mascot name={home.data.mascot} />
          </button>
        )}
      </header>
      <PraisePopup />
      <main className="bw-main">
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/words" element={<Learn />} />
          <Route path="/round" element={<RoundPage />} />
          {(['maths', 'grammar'] as const).map((course) => (
            <Route key={course} path={`/${course}`}>
              <Route index element={<SkillsPage key={course} course={course} />} />
              <Route path="round" element={<SkillRoundPage key={course} course={course} />} />
            </Route>
          ))}
          <Route path="/films/:key" element={<FilmPage />} />
          <Route path="/sats" element={<SatsPage />} />
          <Route path="/sats/paper/:id?" element={<PaperPage />} />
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
