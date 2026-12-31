import { useMemo, useState } from 'react'
import { Auth0Provider, useAuth0, type AppState } from '@auth0/auth0-react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { Link, Navigate, NavLink, Route, Routes, useLocation, useNavigate } from 'react-router-dom'

import { AUTH0_AUDIENCE, AUTH0_CLIENT_ID, AUTH0_DOMAIN } from '../../config/auth'
import { BrainwaveError, createFamilyApi, tryAgain } from '../api'
import { APP_NAME } from '../name'
import { Loading, Problem } from '../ui'
import { CheckWords } from './CheckWords'
import { CurriculumPage } from './CurriculumPage'
import { FilmForGrownUps } from './FilmForGrownUps'
import { FamilyContext, useFamily } from './family'
import { HelpPage } from './HelpPage'
import { ProgressPage } from './ProgressPage'
import { ScanWords } from './ScanWords'
import { Settings } from './Settings'
import { Stories, StoryCheck } from './Stories'

/** Only this application's sign-ins say whose verified address they are, and take CoParent's passwords. */
const CLIENT_ID = import.meta.env.VITE_COPARENT_AUTH0_CLIENT_ID || AUTH0_CLIENT_ID
const BASE = '/grown-ups'

/**
 * The grown-ups' pages, the only part of Brainwave that uses Auth0. They sign in with CoParent's
 * application, because the helpers already have accounts there. That application's Allowed
 * Callback URLs must list `<origin>/grown-ups`.
 */
export function GrownUps() {
  const navigate = useNavigate()
  const returnTo = (state?: AppState) => {
    const target = state?.returnTo
    navigate(typeof target === 'string' && target.startsWith(BASE) ? target : BASE, { replace: true })
  }
  return (
    <Auth0Provider
      domain={AUTH0_DOMAIN}
      clientId={CLIENT_ID}
      authorizationParams={{
        redirect_uri: `${window.location.origin}${BASE}`,
        audience: AUTH0_AUDIENCE,
        scope: 'openid profile email offline_access',
      }}
      cacheLocation="localstorage"
      useRefreshTokens
      useRefreshTokensFallback
      onRedirectCallback={returnTo}
    >
      <Gate />
    </Auth0Provider>
  )
}

/** Asks for a sign-in. Whether the account may come in is for the server to say. */
export function Gate() {
  const { isLoading, isAuthenticated, user, error, loginWithRedirect, logout, getAccessTokenSilently } = useAuth0()
  const { pathname } = useLocation()
  const api = useMemo(() => createFamilyApi(() => getAccessTokenSilently()), [getAccessTokenSilently])
  const [client] = useState(() => new QueryClient({
    defaultOptions: { queries: { retry: tryAgain, refetchOnWindowFocus: false } },
  }))
  const signOut = () => { void logout({ logoutParams: { returnTo: window.location.origin } }) }

  if (isLoading) return <Loading />
  if (!isAuthenticated) {
    return (
      <main className="bw-main bw-centre">
        <p className="bw-logo bw-logo--big">{APP_NAME}</p>
        <h1 className="bw-h1">Grown-ups</h1>
        <p className="bw-lead" role={error ? 'alert' : undefined}>
          {error ? `Sign-in didn’t work: ${error.message}` : 'Sign in to see how they’re getting on, scan words, and set up a laptop. Use the same account as for CoParent.'}
        </p>
        <div className="bw-row bw-row--middle">
          <button type="button" className="bw-btn" onClick={() => void loginWithRedirect({ appState: { returnTo: pathname } })}>Sign in</button>
          <Link className="bw-btn bw-btn--line" to="/">Back to the game</Link>
        </div>
      </main>
    )
  }
  return (
    <QueryClientProvider client={client}>
      <FamilyContext.Provider value={api}><Pages email={user?.email} onSignOut={signOut} /></FamilyContext.Provider>
    </QueryClientProvider>
  )
}

/** Signed in, but the server does not know them. Nearly always the wrong one of their accounts. */
function Refused({ email, onSignOut }: { email?: string; onSignOut: () => void }) {
  return (
    <main className="bw-main bw-centre">
      <p className="bw-logo bw-logo--big">{APP_NAME}</p>
      <h1 className="bw-h1">This account can’t open this game</h1>
      <p className="bw-lead">{email ? <>You’re signed in as <b>{email}</b>. </> : ''}Sign out, then sign in with the address your email about the game was sent to.</p>
      <p className="bw-soft">If that’s the right address and you made a password, look for an email asking you to verify it. Press the link, then sign out and in again here.</p>
      <div className="bw-row bw-row--middle">
        <button type="button" className="bw-btn" onClick={onSignOut}>Sign out</button>
        <Link className="bw-btn bw-btn--line" to="/">Back to the game</Link>
      </div>
    </main>
  )
}

export function Pages({ email, onSignOut }: { email?: string; onSignOut: () => void }) {
  const family = useFamily()
  if (family.error instanceof BrainwaveError && family.error.status === 403) return <Refused email={email} onSignOut={onSignOut} />
  let page
  if (family.error && !family.data) {
    page = <Problem error={family.error} onRetry={() => void family.refetch()} />
  } else if (!family.data) {
    page = <Loading />
  } else {
    const held = family.data
    const needsChild = held.children.length === 0 ? <Navigate to={`${BASE}/settings`} replace /> : null
    page = (
      <Routes>
        <Route path="/" element={needsChild ?? <ProgressPage family={held} />} />
        <Route path="/curriculum" element={needsChild ?? <CurriculumPage family={held} />} />
        <Route path="/films/:key" element={<FilmForGrownUps />} />
        <Route path="/scan" element={needsChild ?? <ScanWords family={held} />} />
        <Route path="/check" element={<CheckWords />} />
        <Route path="/stories" element={<Stories family={held} />} />
        <Route path="/stories/:id" element={<StoryCheck />} />
        <Route path="/help" element={<HelpPage family={held} />} />
        <Route path="/settings" element={<Settings family={held} onSignOut={onSignOut} />} />
        <Route path="*" element={<Navigate to={BASE} replace />} />
      </Routes>
    )
  }
  return (
    <>
      <header className="bw-top">
        <Link to="/" className="bw-logo" aria-label={`${APP_NAME}, back to the game`}>{APP_NAME}</Link>
        <nav aria-label="Main" className="bw-nav">
          <NavLink to={BASE} end>Progress</NavLink>
          <NavLink to={`${BASE}/curriculum`}>Curriculum</NavLink>
          <NavLink to={`${BASE}/scan`}>Scan words</NavLink>
          <NavLink to={`${BASE}/check`}>Listen</NavLink>
          <NavLink to={`${BASE}/stories`}>Stories</NavLink>
          <NavLink to={`${BASE}/settings`}>Settings</NavLink>
          <NavLink to={`${BASE}/help`}>Help</NavLink>
        </nav>
      </header>
      <main className="bw-main bw-grownups">{page}</main>
    </>
  )
}
