import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { RELOCK_AFTER_HIDDEN_MS } from '../../lib/passkey/lock';
import { getUnlockToken, setUnlockToken } from '../../lib/passkey/unlock';

import { PasskeyGate } from './PasskeyGate';

const api = vi.hoisted(() => ({
  fetchPasskeyStatus: vi.fn(),
  startRegistration: vi.fn(),
  finishRegistration: vi.fn(),
  startUnlock: vi.fn(),
  finishUnlock: vi.fn(),
  endUnlock: vi.fn(),
}));
vi.mock('../../lib/passkey/passkeyApi', async (original) => ({
  ...(await original<typeof import('../../lib/passkey/passkeyApi')>()),
  ...api,
}));

const auth = vi.hoisted(() => ({
  isAuthenticated: true,
  logout: vi.fn(),
  loginWithRedirect: vi.fn(),
  getIdTokenClaims: vi.fn(),
}));
vi.mock('@auth0/auth0-react', () => ({ useAuth0: () => auth }));

const ceremony = {
  requestId: 'r1',
  options: { publicKey: { challenge: 'AQID', rpId: 'localhost', user: { id: 'BAUG', name: 'a', displayName: 'a' } } },
};
const fakeCredential = {
  type: 'public-key',
  id: 'AQ',
  rawId: new Uint8Array([1]).buffer,
  getClientExtensionResults: () => ({}),
  response: {
    clientDataJSON: new Uint8Array([2]).buffer,
    authenticatorData: new Uint8Array([3]).buffer,
    attestationObject: new Uint8Array([5]).buffer,
    signature: new Uint8Array([4]).buffer,
    userHandle: null,
    getTransports: () => ['internal'],
  },
};

function renderGate() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  );
  return render(
    <PasskeyGate>
      <p>Family dashboard</p>
    </PasskeyGate>,
    { wrapper },
  );
}

describe('PasskeyGate', () => {
  const credentials = { get: vi.fn(), create: vi.fn() };

  beforeEach(() => {
    setUnlockToken(null);
    Object.values(api).forEach((mock) => mock.mockReset());
    auth.isAuthenticated = true;
    auth.loginWithRedirect.mockReset();
    auth.getIdTokenClaims.mockReset();
    credentials.get.mockReset();
    credentials.create.mockReset();
    vi.stubGlobal('PublicKeyCredential', function PublicKeyCredential() {});
    Object.defineProperty(navigator, 'credentials', { configurable: true, value: credentials });
    api.startUnlock.mockResolvedValue(ceremony);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });

  it('shows the app when the lock is off', async () => {
    api.fetchPasskeyStatus.mockResolvedValue({ required: false, enrolled: false });
    renderGate();
    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();
  });

  it('asks for Face ID as soon as it opens, and shows the app once the server accepts it', async () => {
    api.fetchPasskeyStatus.mockResolvedValue({ required: true, enrolled: true });
    credentials.get.mockResolvedValue(fakeCredential);
    api.finishUnlock.mockResolvedValue('token-1');

    renderGate();

    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();
    expect(api.finishUnlock).toHaveBeenCalledWith('r1', expect.stringContaining('"signature":"BA"'));
    expect(getUnlockToken()).toBe('token-1');
  });

  it('stays locked, quietly, when the phone needs a tap first, and unlocks on the tap', async () => {
    api.fetchPasskeyStatus.mockResolvedValue({ required: true, enrolled: true });
    credentials.get
      .mockRejectedValueOnce(new DOMException('needs a gesture', 'NotAllowedError'))
      .mockResolvedValueOnce(fakeCredential);
    api.finishUnlock.mockResolvedValue('token-2');

    renderGate();

    const unlock = await screen.findByRole('button', { name: 'Unlock' });
    await waitFor(() => expect(unlock).toBeEnabled());
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(screen.queryByText('Family dashboard')).not.toBeInTheDocument();

    fireEvent.click(unlock);
    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();
  });

  it('sets up a passkey straight away after a recent sign-in', async () => {
    api.fetchPasskeyStatus.mockResolvedValue({ required: true, enrolled: false });
    auth.getIdTokenClaims.mockResolvedValue({ __raw: 'id-token', auth_time: Date.now() / 1000 - 30 });
    api.startRegistration.mockResolvedValue(ceremony);
    credentials.create.mockResolvedValue(fakeCredential);
    api.finishRegistration.mockResolvedValue('token-3');

    renderGate();
    const setUp = await screen.findByRole('button', { name: 'Set up Face ID' });
    await waitFor(() => expect(setUp).toBeEnabled());
    fireEvent.click(setUp);

    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();
    expect(api.startRegistration).toHaveBeenCalledWith('id-token');
    expect(api.finishRegistration).toHaveBeenCalledWith('r1', expect.stringContaining('attestationObject'));
  });

  it('asks for a fresh sign-in before adding a passkey when the last one was long ago', async () => {
    api.fetchPasskeyStatus.mockResolvedValue({ required: true, enrolled: false });
    auth.getIdTokenClaims.mockResolvedValue({ __raw: 'id-token', auth_time: Date.now() / 1000 - 86_400 });

    renderGate();
    const signIn = await screen.findByRole('button', { name: 'Sign in to set up' });
    fireEvent.click(signIn);

    expect(api.startRegistration).not.toHaveBeenCalled();
    expect(auth.loginWithRedirect).toHaveBeenCalledWith(
      expect.objectContaining({ authorizationParams: { prompt: 'login', max_age: 0 } }),
    );
  });

  it('locks again after a spell in the background, and ends the unlock on the server', async () => {
    api.fetchPasskeyStatus.mockResolvedValue({ required: true, enrolled: true });
    credentials.get.mockRejectedValue(new DOMException('needs a gesture', 'NotAllowedError'));
    setUnlockToken('token-4');
    renderGate();
    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();

    const now = Date.now();
    const visibility = vi.spyOn(document, 'visibilityState', 'get');
    vi.spyOn(Date, 'now').mockReturnValue(now);
    visibility.mockReturnValue('hidden');
    act(() => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    vi.spyOn(Date, 'now').mockReturnValue(now + RELOCK_AFTER_HIDDEN_MS + 1);
    visibility.mockReturnValue('visible');
    act(() => {
      document.dispatchEvent(new Event('visibilitychange'));
    });

    expect(await screen.findByRole('button', { name: 'Unlock' })).toBeInTheDocument();
    expect(screen.queryByText('Family dashboard')).not.toBeInTheDocument();
    expect(api.endUnlock).toHaveBeenCalledWith('token-4');
    expect(getUnlockToken()).toBeNull();
  });
});
