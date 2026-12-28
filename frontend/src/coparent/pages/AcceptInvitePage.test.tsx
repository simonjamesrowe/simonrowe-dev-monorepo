import { useAuth0 } from '@auth0/auth0-react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { useAcceptInvitation } from '../hooks/api/useInvitations';
import { fetchInvitationPreview, type InvitationPreview } from '../lib/invitations/invitationPreview';
import { clearPendingInvite, pendingInviteToken, savePendingInvite } from '../lib/invitations/pendingInvite';
import { setUnlockToken } from '../lib/passkey/unlock';

import AcceptInvitePage from './AcceptInvitePage';

vi.mock('@auth0/auth0-react', () => ({ useAuth0: vi.fn() }));
vi.mock('../../analytics/analytics', () => ({ track: vi.fn() }));
vi.mock('../hooks/api/useInvitations', () => ({ useAcceptInvitation: vi.fn() }));
vi.mock('../lib/invitations/invitationPreview', () => ({ fetchInvitationPreview: vi.fn() }));

const TOKEN = '3f1c2a9e-7b4d-4c1a-9e2f-0a1b2c3d4e5f';
const GOOGLE_APP_IOS =
  'Mozilla/5.0 (iPhone; CPU iPhone OS 26_5_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) GSA/449.0.0 Mobile/15E148 Safari/604.1';

const pending: InvitationPreview = {
  status: 'pending',
  familyName: 'Rowe family',
  invitedBy: 'Simon Rowe',
  role: 'co-parent',
  email: 'kate@example.com',
  expiresAt: '2026-12-16T14:45:00Z',
};

const mockedUseAuth0 = vi.mocked(useAuth0);
const mockedPreview = vi.mocked(fetchInvitationPreview);
const mutate = vi.fn();
const loginWithRedirect = vi.fn();

function signedIn(isAuthenticated: boolean, extra: Record<string, unknown> = {}) {
  mockedUseAuth0.mockReturnValue({
    isAuthenticated,
    isLoading: false,
    loginWithRedirect,
    getIdTokenClaims: vi.fn().mockResolvedValue({ __raw: 'id-token' }),
    user: isAuthenticated ? { email: 'simon@example.com' } : undefined,
    ...extra,
  } as unknown as ReturnType<typeof useAuth0>);
}

function renderAt(path: string) {
  window.history.replaceState(null, '', path);
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/invitations/accept']}>
        <Routes>
          <Route path="/invitations/accept" element={<AcceptInvitePage />} />
          <Route path="/dashboard" element={<p>Dashboard</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function failWith(status: number, data: Record<string, unknown> = {}) {
  mutate.mockImplementation((_request, { onError }) => onError({ response: { status, data } }));
}

describe('AcceptInvitePage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearPendingInvite();
    signedIn(false);
    mockedPreview.mockResolvedValue({ kind: 'found', preview: pending });
    vi.mocked(useAcceptInvitation).mockReturnValue({ mutate } as unknown as ReturnType<
      typeof useAcceptInvitation
    >);
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
    act(() => setUnlockToken(null));
    window.history.replaceState(null, '', '/');
  });

  it('says who is inviting whom, keeps the link, and takes the token out of the address', async () => {
    renderAt(`/invitations/accept#token=${TOKEN}`);

    expect(
      await screen.findByRole('heading', { name: 'Simon Rowe has invited you to join Rowe family' }),
    ).toBeInTheDocument();
    expect(screen.getByText('kate@example.com')).toBeInTheDocument();
    expect(screen.getByText(/invited as a parent/)).toBeInTheDocument();
    expect(mockedPreview).toHaveBeenCalledWith(TOKEN);
    expect(pendingInviteToken()).toBe(TOKEN);
    expect(window.location.hash).toBe('');
    expect(mutate).not.toHaveBeenCalled();
  });

  it('creates the account with the invited address, freshly, and comes back here', async () => {
    renderAt(`/invitations/accept#token=${TOKEN}`);
    await userEvent.click(await screen.findByRole('button', { name: 'Create my account' }));

    expect(loginWithRedirect).toHaveBeenCalledWith({
      authorizationParams: { max_age: 0, screen_hint: 'signup', login_hint: 'kate@example.com' },
      appState: { returnTo: '/invitations/accept' },
    });
  });

  it('finds the invitation again after a detour that lost the link', async () => {
    savePendingInvite(TOKEN);
    renderAt('/invitations/accept');

    expect(
      await screen.findByRole('heading', { name: 'Simon Rowe has invited you to join Rowe family' }),
    ).toBeInTheDocument();
    expect(mockedPreview).toHaveBeenCalledWith(TOKEN);
  });

  it('sends someone in the Google app to Safari before they sign in', async () => {
    vi.spyOn(navigator, 'userAgent', 'get').mockReturnValue(GOOGLE_APP_IOS);
    const user = userEvent.setup();
    renderAt(`/invitations/accept#token=${TOKEN}`);

    expect(await screen.findByText(/First, open this page in Safari/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Create my account' })).not.toBeInTheDocument();
    // jsdom serves http, where no Safari link can be made; copying is always there.
    await user.click(screen.getByRole('button', { name: 'Copy link' }));
    expect(await navigator.clipboard.readText()).toBe(
      `http://localhost:3000/invitations/accept#token=${TOKEN}`,
    );
    expect(screen.getByText(/Now open Safari, tap the address bar, and paste/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Continue here anyway' }));
    expect(screen.getByRole('button', { name: 'Create my account' })).toBeInTheDocument();
  });

  it('joins once signed in, with the sign-in as proof, and forgets the link', async () => {
    savePendingInvite(TOKEN);
    signedIn(true);
    mutate.mockImplementation((_request, { onSuccess }) =>
      onSuccess({ message: 'ok', invitation: { id: 'i', status: 'accepted' }, family: { id: 'f', name: 'Rowe family' } }),
    );
    renderAt('/invitations/accept');

    expect(await screen.findByRole('heading', { name: "You've joined Rowe family" })).toBeInTheDocument();
    expect(mutate).toHaveBeenCalledTimes(1);
    expect(mutate.mock.calls[0][0]).toEqual({ token: TOKEN, idToken: 'id-token' });
    expect(pendingInviteToken()).toBeNull();

    await userEvent.click(screen.getByRole('button', { name: 'Continue' }));
    expect(screen.getByText('Dashboard')).toBeInTheDocument();
  });

  it('joins with a passkey session alone, sending no ID token', async () => {
    savePendingInvite(TOKEN);
    act(() => setUnlockToken('unlock'));
    mutate.mockImplementation(() => undefined);
    renderAt('/invitations/accept');

    await waitFor(() => expect(mutate).toHaveBeenCalledTimes(1));
    expect(mutate.mock.calls[0][0]).toEqual({ token: TOKEN, idToken: undefined });
  });

  it('asks for a fresh sign-in when the server wants one, and keeps the link', async () => {
    savePendingInvite(TOKEN);
    signedIn(true);
    failWith(403, { code: 'sign_in_again', message: 'Sign in again' });
    renderAt('/invitations/accept');

    expect(await screen.findByRole('heading', { name: "Confirm it's you" })).toBeInTheDocument();
    expect(pendingInviteToken()).toBe(TOKEN);
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(loginWithRedirect).toHaveBeenCalledWith({
      authorizationParams: { max_age: 0, prompt: 'login', login_hint: 'kate@example.com' },
      appState: { returnTo: '/invitations/accept' },
    });
  });

  it('tells someone with a new password account to verify their address, not to sign in again', async () => {
    savePendingInvite(TOKEN);
    signedIn(true, { user: { email: 'kate@example.com', email_verified: false } });
    failWith(401, { message: 'Verified email is required' });
    renderAt('/invitations/accept');

    expect(
      await screen.findByRole('heading', { name: 'Verify your email address' }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: "Confirm it's you" })).not.toBeInTheDocument();
    expect(pendingInviteToken()).toBe(TOKEN);
    // A new sign-in is what fetches a token that says the address is now verified.
    await userEvent.click(screen.getByRole('button', { name: "I've verified it, sign in" }));
    expect(loginWithRedirect).toHaveBeenCalledWith({
      authorizationParams: { max_age: 0, prompt: 'login', login_hint: 'kate@example.com' },
      appState: { returnTo: '/invitations/accept' },
    });
  });

  it('explains both ways to make an account, and links to the help page', async () => {
    renderAt(`/invitations/accept#token=${TOKEN}`);

    expect(await screen.findByText('Continue with Google')).toBeInTheDocument();
    expect(screen.getByText('make up a password')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Watch how to join/ })).toHaveAttribute('href', '/help');
  });

  it('names both addresses when signed in as someone else', async () => {
    savePendingInvite(TOKEN);
    signedIn(true);
    failWith(403, { message: 'This invitation is for another email address' });
    renderAt('/invitations/accept');

    expect(
      await screen.findByRole('heading', { name: 'This invitation is for a different address' }),
    ).toBeInTheDocument();
    expect(screen.getByText('simon@example.com')).toBeInTheDocument();
    expect(screen.getByText('kate@example.com')).toBeInTheDocument();
    // Kept, so signing in with the right account still joins.
    expect(pendingInviteToken()).toBe(TOKEN);
  });

  it('lets someone signed in as another person give up the invitation and use the app', async () => {
    savePendingInvite(TOKEN);
    signedIn(true);
    failWith(403, { message: 'This invitation is for another email address' });
    renderAt('/invitations/accept');

    await userEvent.click(
      await screen.findByRole('button', { name: 'Not joining? Continue as simon@example.com' }),
    );
    expect(screen.getByText('Dashboard')).toBeInTheDocument();
    // Forgotten, or every later sign-in on this device would be sent back here.
    expect(pendingInviteToken()).toBeNull();
  });

  it('forgets an invitation the server says cannot be accepted', async () => {
    savePendingInvite(TOKEN);
    signedIn(true);
    failWith(400, { message: 'Invitation has expired' });
    renderAt('/invitations/accept');

    expect(await screen.findByText(/Invitation has expired\. If you were sent/)).toBeInTheDocument();
    expect(pendingInviteToken()).toBeNull();
  });

  it('keeps the invitation when CoParent cannot be reached, and tries again', async () => {
    savePendingInvite(TOKEN);
    signedIn(true);
    mutate.mockImplementationOnce((_request, { onError }) => onError(new Error('Network Error')));
    renderAt('/invitations/accept');

    expect(await screen.findByRole('heading', { name: "That didn't work" })).toBeInTheDocument();
    expect(pendingInviteToken()).toBe(TOKEN);
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(mutate).toHaveBeenCalledTimes(2));
  });

  it('explains a superseded link and forgets it', async () => {
    mockedPreview.mockResolvedValue({ kind: 'not-found' });
    renderAt(`/invitations/accept#token=${TOKEN}`);

    expect(
      await screen.findByRole('heading', { name: 'This invitation link no longer works' }),
    ).toBeInTheDocument();
    await waitFor(() => expect(pendingInviteToken()).toBeNull());
  });

  it('tells someone with an expired invitation who to ask', async () => {
    mockedPreview.mockResolvedValue({ kind: 'found', preview: { ...pending, status: 'expired' } });
    renderAt(`/invitations/accept#token=${TOKEN}`);

    expect(await screen.findByText(/Ask Simon to send a new one/)).toBeInTheDocument();
  });

  it('still lets someone sign up when the preview cannot be read', async () => {
    mockedPreview.mockResolvedValue({ kind: 'unavailable' });
    renderAt(`/invitations/accept#token=${TOKEN}`);

    expect(
      await screen.findByRole('heading', { name: 'You have been invited to CoParent' }),
    ).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Create my account' }));
    expect(loginWithRedirect).toHaveBeenCalledWith({
      authorizationParams: { max_age: 0, screen_hint: 'signup' },
      appState: { returnTo: '/invitations/accept' },
    });
  });

  it('offers to sign in when there is no invitation at all', async () => {
    renderAt('/invitations/accept');
    expect(
      await screen.findByRole('heading', { name: "We couldn't find your invitation" }),
    ).toBeInTheDocument();
    expect(mockedPreview).not.toHaveBeenCalled();
  });
});
