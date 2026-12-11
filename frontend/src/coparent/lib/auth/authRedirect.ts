/**
 * Sends the person where the sign-in was started from (`appState.returnTo`, same origin only).
 *
 * The router is already showing `/auth/callback` by the time Auth0 calls this, and it does not
 * notice `history.replaceState`, so the popstate below is what makes it move. Without it the
 * address changed and the page did not: someone signing in from an invitation stayed on the
 * callback, which sent a new person to "set up your family" instead of joining (2026-12-09).
 * The history entry's own state is kept, so the router's position count stays right.
 */
export function handleAuthRedirect(appState?: { returnTo?: string }) {
  const fallback = new URL('/auth/callback', window.location.origin);
  const returnTo = typeof appState?.returnTo === 'string' ? appState.returnTo : fallback.pathname;
  const requested = new URL(returnTo, window.location.origin);
  const target = requested.origin === window.location.origin ? requested : fallback;
  window.history.replaceState(
    window.history.state,
    '',
    `${target.pathname}${target.search}${target.hash}`,
  );
  window.dispatchEvent(new PopStateEvent('popstate', { state: window.history.state }));
}
