import { afterEach, describe, expect, it, vi } from 'vitest';

import { handleAuthRedirect } from './authRedirect';

describe('handleAuthRedirect', () => {
  afterEach(() => {
    window.history.replaceState(null, '', '/');
  });

  it('moves to the page the sign-in started from, and tells the router', () => {
    window.history.replaceState(null, '', '/auth/callback?code=abc&state=def');
    const popped = vi.fn();
    window.addEventListener('popstate', popped);

    handleAuthRedirect({ returnTo: '/invitations/accept' });

    window.removeEventListener('popstate', popped);
    expect(window.location.pathname).toBe('/invitations/accept');
    expect(window.location.search).toBe('');
    // React Router never sees replaceState: without the event it kept rendering the callback.
    expect(popped).toHaveBeenCalledTimes(1);
  });

  it('never leaves the site', () => {
    window.history.replaceState(null, '', '/auth/callback?code=abc');
    handleAuthRedirect({ returnTo: 'https://evil.example/phish' });
    expect(window.location.pathname).toBe('/auth/callback');
    expect(window.location.search).toBe('');
  });

  it('lands on the callback when there is nowhere to return to', () => {
    window.history.replaceState(null, '', '/auth/callback?code=abc');
    handleAuthRedirect(undefined);
    expect(window.location.pathname).toBe('/auth/callback');
  });
});
