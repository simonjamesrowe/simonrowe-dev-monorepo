import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import App from './App';
import { ToastProvider } from './components/ui/ToastProvider';
import { apiClient } from './lib/api/client';
import { IDLE_LAST_ACTIVITY_KEY } from './lib/auth/idleActivity';
import { hasPasskeyOnDevice, rememberPasskeyOnDevice } from './lib/passkey/device';
import { getUnlockToken, setUnlockToken } from './lib/passkey/unlock';

const auth = vi.hoisted(() => ({
  isAuthenticated: false,
  isLoading: false,
  user: undefined as { name: string } | undefined,
  logout: vi.fn(),
  loginWithRedirect: vi.fn(),
  getIdTokenClaims: vi.fn(),
  getAccessTokenSilently: vi.fn(async () => 'auth0-token'),
}));
vi.mock('@auth0/auth0-react', () => ({ useAuth0: () => auth }));
vi.mock('./lib/pwa', async (original) => ({
  ...(await original<typeof import('./lib/pwa')>()),
  initDB: vi.fn(async () => undefined),
  initSync: vi.fn(),
}));

vi.mock('./pages/DashboardPage', () => ({ default: () => <p>Dashboard page</p> }));

const HOUR = 60 * 60 * 1000;
const family = {
  id: 'f1',
  name: 'Morgan',
  timeZone: 'Europe/London',
  parentIds: ['p1'],
  childIds: [],
  invitationIds: [],
  createdAt: '2026-01-01T00:00:00Z',
  membership: { kind: 'parent', role: 'primary', permissions: ['ONBOARDING', 'LEARNING'] },
};

/** Requests made, as `GET /path`. */
let asked: string[] = [];
let status: () => Promise<unknown>;

function answer(url: string): unknown {
  if (url === '/passkeys/status') return status();
  if (url === '/families') return [family];
  if (url === '/onboarding/f1') return { familyId: 'f1', isComplete: true, completedSteps: [] };
  if (url === '/me') return { auth0Id: 'a', email: 'alex@example.com', profiles: [], isNewUser: false };
  if (url === '/assistant/config') return { enabled: false };
  if (url.endsWith('/learning')) return { children: [], gameUrl: null, weeklyEmail: true };
  return [];
}

function openAt(path: string) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <ToastProvider>
        <MemoryRouter initialEntries={[path]}>
          <App />
        </MemoryRouter>
      </ToastProvider>
    </QueryClientProvider>,
  );
}

const lastUsed = (ago: number) =>
  window.localStorage.setItem(IDLE_LAST_ACTIVITY_KEY, String(Date.now() - ago));

describe('opening CoParent after a while away', () => {
  const adapter = apiClient.defaults.adapter;

  beforeEach(() => {
    window.localStorage.clear();
    setUnlockToken(null);
    auth.isAuthenticated = false;
    auth.logout.mockReset();
    asked = [];
    status = async () => ({ required: true, enrolled: true });
    vi.stubGlobal('matchMedia', vi.fn(() => ({ matches: false, addEventListener: vi.fn(), removeEventListener: vi.fn() })));
    vi.stubGlobal('fetch', vi.fn(async () => new Response(null, { status: 204 })));
    apiClient.defaults.adapter = async (config) => {
      asked.push(`${config.method?.toUpperCase()} ${config.url}`);
      return { data: await answer(config.url ?? ''), status: 200, statusText: 'OK', headers: {}, config };
    };
  });

  afterEach(() => {
    cleanup(); // Before the real adapter is back, or a late query would reach for the network.
    apiClient.defaults.adapter = adapter;
    vi.unstubAllGlobals();
  });

  it('stays open, on the page asked for, once unlocked', async () => {
    rememberPasskeyOnDevice();
    lastUsed(5 * HOUR);
    openAt('/learning');
    expect(await screen.findByRole('button', { name: 'Unlock' })).toBeInTheDocument();

    act(() => setUnlockToken('session'));

    expect(await screen.findByRole('heading', { name: 'Learning', level: 1 })).toBeInTheDocument();
    expect(getUnlockToken()).toBe('session');
    // It used to be taken for "no lock" while the status was loading, and signed out.
    expect(hasPasskeyOnDevice()).toBe(true);
  });

  it('locks when left idle, and the next unlock holds', async () => {
    rememberPasskeyOnDevice();
    openAt('/learning');
    act(() => setUnlockToken('first'));
    expect(await screen.findByRole('heading', { name: 'Learning', level: 1 })).toBeInTheDocument();

    lastUsed(5 * HOUR);
    act(() => {
      window.dispatchEvent(
        new StorageEvent('storage', {
          key: IDLE_LAST_ACTIVITY_KEY,
          newValue: window.localStorage.getItem(IDLE_LAST_ACTIVITY_KEY),
        }),
      );
    });
    expect(await screen.findByRole('button', { name: 'Unlock' })).toBeInTheDocument();
    expect(getUnlockToken()).toBeNull();

    act(() => setUnlockToken('second'));
    expect(await screen.findByRole('heading', { name: 'Learning', level: 1 })).toBeInTheDocument();
    expect(getUnlockToken()).toBe('second');
  });

  it('never signs out of Auth0 for being idle before the server says whether there is a lock', async () => {
    auth.isAuthenticated = true;
    status = () => new Promise(() => undefined);
    lastUsed(5 * HOUR);
    openAt('/learning');

    await waitFor(() => expect(asked).toContain('GET /passkeys/status'));
    expect(auth.logout).not.toHaveBeenCalled();
  });

  it('asks for nothing the lock would refuse while it is locked', async () => {
    auth.isAuthenticated = true;
    openAt('/learning');
    expect(await screen.findByRole('button', { name: 'Unlock' })).toBeInTheDocument();
    expect(asked).not.toContain('GET /assistant/config');
  });

  it('still signs out when idle if the lock is switched off', async () => {
    auth.isAuthenticated = true;
    status = async () => ({ required: false, enrolled: false });
    lastUsed(5 * HOUR);
    openAt('/learning');
    await waitFor(() => expect(auth.logout).toHaveBeenCalled());
  });

  it('sends an address with no page to the dashboard', async () => {
    openAt('/nowhere');
    act(() => setUnlockToken('session'));
    expect(await screen.findByText('Dashboard page')).toBeInTheDocument();
  });
});
