import { Auth0Provider } from '@auth0/auth0-react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import React from 'react';
import ReactDOM from 'react-dom/client';
import { BrowserRouter } from 'react-router-dom';

import { AnalyticsIdentity } from '../analytics/AnalyticsIdentity';
import { initAnalytics } from '../analytics/analytics';
import { AUTH0_AUDIENCE, AUTH0_DOMAIN } from '../config/auth';
import App from './App';
import { CrashBoundary } from './components/CrashBoundary';
import { ToastProvider } from './components/ui/ToastProvider';
import { TestAuthProvider } from './lib/auth/TestAuthProvider';
import '../styles.css';

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 1000 * 60, // 1 minute
      retry: 1,
    },
  },
});

const auth0ClientId = import.meta.env.VITE_COPARENT_AUTH0_CLIENT_ID;
const auth0RedirectUri = `${window.location.origin}/auth/callback`;
const auth0Audience = import.meta.env.VITE_COPARENT_AUTH0_AUDIENCE || AUTH0_AUDIENCE;
const isE2ETestMode = import.meta.env.VITE_E2E_TEST_MODE === 'true';

function handleAuthRedirect(appState?: { returnTo?: string }) {
  const fallback = new URL('/auth/callback', window.location.origin);
  const returnTo = typeof appState?.returnTo === 'string' ? appState.returnTo : fallback.pathname;
  const requested = new URL(returnTo, window.location.origin);
  const target = requested.origin === window.location.origin ? requested : fallback;
  window.history.replaceState(null, '', `${target.pathname}${target.search}${target.hash}`);
}

if (!isE2ETestMode && !auth0ClientId) {
  throw new Error('Missing CoParent Auth0 client configuration.');
}

// offline_access asks for a refresh token, which keeps someone signed in for weeks instead of
// until Safari drops the Auth0 session cookie. That is safe only because of the passkey lock
// (components/auth/PasskeyGate.tsx): the server answers nothing until Face ID or the phone's PIN
// unlocks the app. The CoParent application in Auth0 needs Refresh Token Rotation switched on;
// until it is, Auth0 issues no refresh token and the SDK falls back to the old silent sign-in.
//
// max_age is there for auth_time: Auth0 puts it in the ID token only when the sign-in asks for a
// max_age, and adding a passkey needs it (the server's RecentSignIn). Without it the first sign-in
// always said "sign in once more". Thirty days matches the refresh token's maximum lifetime.
const authorizationParams: {
  redirect_uri: string;
  audience?: string;
  scope: string;
  max_age: number;
} = {
  redirect_uri: auth0RedirectUri,
  scope: 'openid profile email offline_access',
  max_age: 30 * 24 * 60 * 60,
};

if (auth0Audience) {
  authorizationParams.audience = auth0Audience;
}

initAnalytics('coparent');

function AppProviders() {
  return (
    <QueryClientProvider client={queryClient}>
      <AnalyticsIdentity />
      <ToastProvider>
        <BrowserRouter>
          {/* Everything in CoParent is private to a family, so the whole app is masked: replay
              shows no text and autocapture records no clicked text. Images are blocked by
              REPLAY_POLICIES.coparent. */}
          <div className="coparent-app" data-amp-mask>
            <App />
          </div>
        </BrowserRouter>
      </ToastProvider>
    </QueryClientProvider>
  );
}

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <CrashBoundary>
      {isE2ETestMode ? (
        <TestAuthProvider>
          <AppProviders />
        </TestAuthProvider>
      ) : (
        <Auth0Provider
          domain={AUTH0_DOMAIN}
          clientId={auth0ClientId!}
          authorizationParams={authorizationParams}
          cacheLocation="localstorage"
          useRefreshTokens
          useRefreshTokensFallback
          onRedirectCallback={handleAuthRedirect}
        >
          <AppProviders />
        </Auth0Provider>
      )}
    </CrashBoundary>
  </React.StrictMode>,
);
