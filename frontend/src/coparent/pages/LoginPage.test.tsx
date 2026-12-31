import { useAuth0 } from '@auth0/auth0-react';
import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import type * as ReactRouterDom from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { clearPendingInvite, savePendingInvite } from '../lib/invitations/pendingInvite';
import { setUnlockToken } from '../lib/passkey/unlock';

import LoginPage from './LoginPage';

const navigateMock = vi.fn();
const loginWithRedirectMock = vi.fn();

vi.mock('@auth0/auth0-react', () => ({
  useAuth0: vi.fn(),
}));

vi.mock('../lib/auth/clearAuth0Cache', () => ({
  clearAuth0Cache: vi.fn(),
}));

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual<typeof ReactRouterDom>('react-router-dom');
  return {
    ...actual,
    useNavigate: () => navigateMock,
  };
});

const mockedUseAuth0 = vi.mocked(useAuth0);

describe('LoginPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockedUseAuth0.mockReturnValue({
      loginWithRedirect: loginWithRedirectMock,
      isAuthenticated: false,
      isLoading: false,
    } as unknown as ReturnType<typeof useAuth0>);
  });

  it('renders sign in and create account buttons', () => {
    render(
      <MemoryRouter>
        <LoginPage />
      </MemoryRouter>,
    );

    expect(screen.getByRole('button', { name: 'Sign in' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Create account' })).toBeInTheDocument();
  });

  it('asks Auth0 for a fresh sign-in, so a passkey can be added straight after it', async () => {
    const user = userEvent.setup();

    render(
      <MemoryRouter>
        <LoginPage />
      </MemoryRouter>,
    );

    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    // max_age 0: an old single sign-on session's auth_time would make the passkey setup ask for
    // a second sign-in.
    expect(loginWithRedirectMock).toHaveBeenCalledWith({ authorizationParams: { max_age: 0 } });
  });

  it('comes back to the whole address someone was sent here from, not just its page', async () => {
    const user = userEvent.setup();
    const from = { pathname: '/expenses', search: '?expense=e1', hash: '' };
    render(
      <MemoryRouter initialEntries={[{ pathname: '/login', state: { from } }]}>
        <LoginPage />
      </MemoryRouter>,
    );

    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(loginWithRedirectMock).toHaveBeenCalledWith(
      expect.objectContaining({ appState: { returnTo: '/expenses?expense=e1' } }),
    );

    act(() => setUnlockToken('session'));
    expect(navigateMock).toHaveBeenCalledWith('/expenses?expense=e1', { replace: true });
    act(() => setUnlockToken(null));
  });

  it('calls loginWithRedirect with signup hint on create account click', async () => {
    const user = userEvent.setup();

    render(
      <MemoryRouter>
        <LoginPage />
      </MemoryRouter>,
    );

    await user.click(screen.getByRole('button', { name: 'Create account' }));
    expect(loginWithRedirectMock).toHaveBeenCalledWith({
      authorizationParams: {
        max_age: 0,
        screen_hint: 'signup',
      },
    });
  });

  it('hands someone part way through joining a family back to their invitation', () => {
    savePendingInvite('3f1c2a9e-7b4d-4c1a-9e2f-0a1b2c3d4e5f');
    try {
      render(
        <MemoryRouter>
          <LoginPage />
        </MemoryRouter>,
      );
      expect(navigateMock).toHaveBeenCalledWith('/invitations/accept', { replace: true });
    } finally {
      clearPendingInvite();
    }
  });
});
