import { useAuth0 } from '@auth0/auth0-react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { useCurrentUser } from '../../hooks/api/useParents';
import { setUnlockToken } from '../../lib/passkey/unlock';

import { AuthCallback } from './AuthCallback';

vi.mock('@auth0/auth0-react', () => ({
  useAuth0: vi.fn(),
}));

vi.mock('../../hooks/api/useParents', () => ({
  useCurrentUser: vi.fn(),
}));

const passkeyApi = vi.hoisted(() => ({
  fetchPasskeyStatus: vi.fn(),
  startUnlock: vi.fn(),
  endUnlock: vi.fn(),
}));
vi.mock('../../lib/passkey/passkeyApi', async (original) => ({
  ...(await original<typeof import('../../lib/passkey/passkeyApi')>()),
  ...passkeyApi,
}));

function withQueries({ children }: { children: ReactNode }) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return <QueryClientProvider client={client}>{children}</QueryClientProvider>;
}

const mockedUseAuth0 = vi.mocked(useAuth0);
const mockedUseCurrentUser = vi.mocked(useCurrentUser);

describe('AuthCallback', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockedUseAuth0.mockReturnValue({
      isAuthenticated: true,
      isLoading: false,
      error: undefined,
      logout: vi.fn(),
    } as unknown as ReturnType<typeof useAuth0>);
    passkeyApi.fetchPasskeyStatus.mockResolvedValue({ required: false, enrolled: false });
  });

  afterEach(() => {
    act(() => setUnlockToken(null));
  });

  it('asks for the passkey before loading the profile, then carries on signing in', async () => {
    passkeyApi.fetchPasskeyStatus.mockResolvedValue({ required: true, enrolled: true });
    // The unlock is never answered here: the lock screen just has to be what shows.
    passkeyApi.startUnlock.mockReturnValue(new Promise(() => {}));
    mockedUseCurrentUser.mockReturnValue({
      data: undefined,
      isLoading: true,
      isFetching: true,
      isError: false,
      refetch: vi.fn(),
    } as unknown as ReturnType<typeof useCurrentUser>);

    render(
      <MemoryRouter initialEntries={['/auth/callback']}>
        <AuthCallback />
      </MemoryRouter>,
      { wrapper: withQueries },
    );

    // Loading the profile while locked is refused with 423, which ended every sign-in on
    // "We couldn't finish signing you in".
    expect(await screen.findByRole('heading', { name: 'CoParent is locked' })).toBeInTheDocument();
    expect(mockedUseCurrentUser).not.toHaveBeenCalledWith(true);

    act(() => setUnlockToken('unlocked'));

    await waitFor(() => expect(mockedUseCurrentUser).toHaveBeenCalledWith(true));
  });

  it('shows a recoverable error when the current-user request fails', async () => {
    const user = userEvent.setup();
    const refetch = vi.fn();
    mockedUseCurrentUser.mockReturnValue({
      data: undefined,
      isLoading: false,
      isFetching: false,
      isError: true,
      error: new Error('Request failed with status code 401'),
      refetch,
    } as unknown as ReturnType<typeof useCurrentUser>);

    render(
      <MemoryRouter initialEntries={['/auth/callback']}>
        <AuthCallback />
      </MemoryRouter>,
      { wrapper: withQueries },
    );

    expect(
      await screen.findByRole('heading', { name: "We couldn't finish signing you in" }),
    ).toBeInTheDocument();
    expect(screen.getByText(/couldn't load your CoParent profile/i)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Try again' }));

    expect(refetch).toHaveBeenCalledOnce();
  });

  it('returns to login after an Auth0 callback error', async () => {
    const user = userEvent.setup();
    mockedUseAuth0.mockReturnValue({
      isAuthenticated: false,
      isLoading: false,
      error: new Error('Invalid state'),
    } as unknown as ReturnType<typeof useAuth0>);
    mockedUseCurrentUser.mockReturnValue({
      data: undefined,
      isLoading: false,
      isFetching: false,
      isError: false,
      refetch: vi.fn(),
    } as unknown as ReturnType<typeof useCurrentUser>);

    render(
      <MemoryRouter initialEntries={['/auth/callback']}>
        <Routes>
          <Route path="/auth/callback" element={<AuthCallback />} />
          <Route path="/login" element={<p>Login page</p>} />
        </Routes>
      </MemoryRouter>,
      { wrapper: withQueries },
    );

    await user.click(await screen.findByRole('button', { name: 'Return to login' }));
    expect(screen.getByText('Login page')).toBeInTheDocument();
  });
});
