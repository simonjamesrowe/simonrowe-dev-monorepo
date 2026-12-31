import { useMemo, useState } from 'react'
import { Auth0Provider, useAuth0, type AppState } from '@auth0/auth0-react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { Link, Navigate, NavLink, Route, Routes, useLocation, useNavigate } from 'react-router-dom'

import { AUTH0_AUDIENCE, AUTH0_CLIENT_ID, AUTH0_DOMAIN } from '../../config/auth'
import { createFamilyApi } from '../api'
import { APP_NAME } from '../name'
import { Loading, Problem } from '../ui'
import { CheckWords } from './CheckWords'
import { CurriculumPage } from './CurriculumPage'
import { FilmForGrownUps } from './FilmForGrownUps'
import { FamilyContext, useFamily } from './family'
import { ProgressPage } from './ProgressPage'
import { ScanWords } from './ScanWords'
import { Settings } from './Settings'
import { Stories, StoryCheck } from './Stories'

const ROLES_CLAIM = 'https://simonrowe.dev/roles'
const ADMIN_ROLE = 'DEV_PORTAL_ADMIN'
const BASE = '/grown-ups'

/**
 * The grown-ups' pages, the only part of Brainwave that uses Auth0. They sign in with the main
 * site's application, as Meals does, because its token already carries the role the server checks.
 * That application's Allowed Callback URLs must list `<origin>/grown-ups`.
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
      clientId={AUTH0_CLIENT_ID}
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

/** Only so that a visitor without the role reads a sentence. The server refuses them regardless. */
export function Gate() {
  const { isLoading, isAuthenticated, user, error, loginWithRedirect, logout, getAccessTokenSilently } = useAuth0()
  const { pathname } = useLocation()
  const api = useMemo(() => createFamilyApi(() => getAccessTokenSilently()), [getAccessTokenSilently])
  const [client] = useState(() => new QueryClient({
    defaultOptions: { queries: { retry: 1, refetchOnWindowFocus: false } },
  }))
  const signOut = () => { void logout({ logoutParams: { returnTo: window.location.origin } }) }

  if (isLoading) return <Loading />
  const roles: unknown = user?.[ROLES_CLAIM]
  if (!isAuthenticated || !Array.isArray(roles) || !roles.includes(ADMIN_ROLE)) {
    return (
      <main className="bw-main bw-centre">
        <p className="bw-logo bw-logo--big">{APP_NAME}</p>
        <h1 className="bw-h1">Grown-ups</h1>
        <p className="bw-lead" role={error ? 'alert' : undefined}>
          {error ? `Sign-in didn’t work: ${error.message}` : isAuthenticated ? 'This account can’t open this game.' : 'Sign in to scan words, see how they’re getting on, and set up a laptop.'}
        </p>
        <div className="bw-row bw-row--middle">
          {isAuthenticated
            ? <button type="button" className="bw-btn" onClick={signOut}>Sign out</button>
            : <button type="button" className="bw-btn" onClick={() => void loginWithRedirect({ appState: { returnTo: pathname } })}>Sign in</button>}
          <Link className="bw-btn bw-btn--line" to="/">Back to the game</Link>
        </div>
      </main>
    )
  }
  return (
    <QueryClientProvider client={client}>
      <FamilyContext.Provider value={api}><Pages onSignOut={signOut} /></FamilyContext.Provider>
    </QueryClientProvider>
  )
}

export function Pages({ onSignOut }: { onSignOut: () => void }) {
  const family = useFamily()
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
        </nav>
      </header>
      <main className="bw-main bw-grownups">{page}</main>
    </>
  )
}
