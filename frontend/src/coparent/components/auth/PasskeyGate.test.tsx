import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { hasPasskeyOnDevice, rememberPasskeyOnDevice } from '../../lib/passkey/device';
import { RELOCK_AFTER_HIDDEN_MS } from '../../lib/passkey/lock';
import { getUnlockToken, setUnlockToken } from '../../lib/passkey/unlock';
import { CEREMONY_FRESH_MS, forgetRecentSignIn } from '../../lib/passkey/usePasskeySignIn';

import { PasskeyGate } from './PasskeyGate';

const api = vi.hoisted(() => ({
  fetchPasskeyStatus: vi.fn(),
  startRegistration: vi.fn(),
  finishRegistration: vi.fn(),
  startSignIn: vi.fn(),
  finishSignIn: vi.fn(),
  endUnlock: vi.fn(),
}));
vi.mock('../../lib/passkey/passkeyApi', async (original) => ({
  ...(await original<typeof import('../../lib/passkey/passkeyApi')>()),
  ...api,
}));

const update = vi.hoisted(() => ({ isUpdateReady: vi.fn(), applyUpdate: vi.fn() }));
vi.mock('../../lib/pwa/appUpdate', () => update);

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
    update.isUpdateReady.mockReset().mockReturnValue(false);
    update.applyUpdate.mockReset();
    auth.isAuthenticated = true;
    auth.logout.mockReset();
    auth.loginWithRedirect.mockReset();
    auth.getIdTokenClaims.mockReset();
    credentials.get.mockReset();
    credentials.create.mockReset();
    vi.stubGlobal('PublicKeyCredential', function PublicKeyCredential() {});
    Object.defineProperty(navigator, 'credentials', { configurable: true, value: credentials });
    api.startSignIn.mockResolvedValue(ceremony);
    window.localStorage.clear();
    forgetRecentSignIn();
  });

  afterEach(() => {
    vi.restoreAllMocks();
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
    api.finishSignIn.mockResolvedValue('token-1');

    renderGate();

    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();
    expect(api.finishSignIn).toHaveBeenCalledWith('r1', expect.stringContaining('"signature":"BA"'));
    expect(getUnlockToken()).toBe('token-1');
  });

  it('stays locked, quietly, when the phone needs a tap first, and unlocks on the tap', async () => {
    api.fetchPasskeyStatus.mockResolvedValue({ required: true, enrolled: true });
    credentials.get
      .mockRejectedValueOnce(new DOMException('needs a gesture', 'NotAllowedError'))
      .mockResolvedValueOnce(fakeCredential);
    api.finishSignIn.mockResolvedValue('token-2');

    renderGate();

    const unlock = await screen.findByRole('button', { name: 'Unlock' });
    await waitFor(() => expect(unlock).toBeEnabled());
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(screen.queryByText('Family dashboard')).not.toBeInTheDocument();

    fireEvent.click(unlock);
    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();
  });

  it('opens with Face ID alone, with no Auth0 session, once this device has a passkey', async () => {
    auth.isAuthenticated = false;
    rememberPasskeyOnDevice();
    credentials.get.mockResolvedValue(fakeCredential);
    api.finishSignIn.mockResolvedValue('session-1');

    renderGate();

    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();
    expect(getUnlockToken()).toBe('session-1');
    // Nothing was asked of Auth0, and the lock's status needs no Auth0 either.
    expect(auth.loginWithRedirect).not.toHaveBeenCalled();
    expect(api.fetchPasskeyStatus).not.toHaveBeenCalled();
  });

  it('leaves a device that has never had a passkey to the sign-in page', async () => {
    auth.isAuthenticated = false;
    renderGate();
    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();
    expect(api.startSignIn).not.toHaveBeenCalled();
  });

  it('remembers the device once its first passkey is set up', async () => {
    api.fetchPasskeyStatus.mockResolvedValue({ required: true, enrolled: false });
    auth.getIdTokenClaims.mockResolvedValue({ __raw: 'id-token', auth_time: Date.now() / 1000 - 30 });
    api.startRegistration.mockResolvedValue(ceremony);
    credentials.create.mockResolvedValue(fakeCredential);
    api.finishRegistration.mockResolvedValue('token-5');

    renderGate();
    const setUp = await screen.findByRole('button', { name: 'Set up Face ID' });
    await waitFor(() => expect(setUp).toBeEnabled());
    fireEvent.click(setUp);

    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();
    expect(hasPasskeyOnDevice()).toBe(true);
  });

  it('offers the passkey by itself straight after the first sign-in, with no tap', async () => {
    api.fetchPasskeyStatus.mockResolvedValue({ required: true, enrolled: false });
    auth.getIdTokenClaims.mockResolvedValue({ __raw: 'id-token', auth_time: Date.now() / 1000 - 5 });
    api.startRegistration.mockResolvedValue(ceremony);
    credentials.create.mockResolvedValue(fakeCredential);
    api.finishRegistration.mockResolvedValue('token-6');

    renderGate();

    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();
    expect(credentials.create).toHaveBeenCalledOnce();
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

  /** Hides the page, lets `ms` pass, and shows it again. */
  function away(ms: number) {
    const now = Date.now();
    const visibility = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden');
    act(() => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    vi.spyOn(Date, 'now').mockReturnValue(now + ms);
    visibility.mockReturnValue('visible');
    act(() => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
  }

  it('loads a waiting update when it locks, and not when signing out', async () => {
    api.fetchPasskeyStatus.mockResolvedValue({ required: true, enrolled: true });
    credentials.get.mockRejectedValue(new DOMException('needs a gesture', 'NotAllowedError'));
    setUnlockToken('token-7');
    renderGate();
    update.isUpdateReady.mockReturnValue(true);

    away(RELOCK_AFTER_HIDDEN_MS + 1);
    expect(update.applyUpdate).toHaveBeenCalledOnce();

    // A reload here would race the sign-out for the page.
    fireEvent.click(await screen.findByRole('button', { name: 'Sign out' }));
    expect(auth.logout).toHaveBeenCalledOnce();
    expect(update.applyUpdate).toHaveBeenCalledOnce();
  });

  it('waits for someone to be there before asking for Face ID', async () => {
    auth.isAuthenticated = false;
    rememberPasskeyOnDevice();
    credentials.get.mockResolvedValue(fakeCredential);
    api.finishSignIn.mockResolvedValue('session-2');
    const visibility = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden');
    renderGate();
    expect(api.startSignIn).not.toHaveBeenCalled();

    visibility.mockReturnValue('visible');
    act(() => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();
  });

  it('replaces a sign-in the server is about to forget, so the first tap still works', async () => {
    auth.isAuthenticated = false;
    rememberPasskeyOnDevice();
    credentials.get
      .mockRejectedValueOnce(new DOMException('needs a gesture', 'NotAllowedError'))
      .mockResolvedValueOnce(fakeCredential);
    api.startSignIn
      .mockResolvedValueOnce(ceremony)
      .mockResolvedValueOnce({ ...ceremony, requestId: 'old' })
      .mockResolvedValueOnce({ ...ceremony, requestId: 'new' });
    api.finishSignIn.mockResolvedValue('session-3');
    renderGate();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Unlock' })).toBeEnabled());
    expect(api.startSignIn).toHaveBeenCalledTimes(2);

    away(CEREMONY_FRESH_MS + 1);
    await waitFor(() => expect(api.startSignIn).toHaveBeenCalledTimes(3));
    await waitFor(() => expect(screen.getByRole('button', { name: 'Unlock' })).toBeEnabled());
    fireEvent.click(screen.getByRole('button', { name: 'Unlock' }));

    expect(await screen.findByText('Family dashboard')).toBeInTheDocument();
    expect(api.finishSignIn).toHaveBeenCalledWith('new', expect.anything());
  });

  it('can try again after opening with no connection', async () => {
    auth.isAuthenticated = false;
    rememberPasskeyOnDevice();
    api.startSignIn.mockRejectedValueOnce(new Error('Network Error'));
    renderGate();
    expect(await screen.findByRole('alert')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Unlock' }));
    await waitFor(() => expect(screen.queryByRole('alert')).not.toBeInTheDocument());
    await waitFor(() => expect(api.startSignIn).toHaveBeenCalledTimes(2));
  });

  it("sends someone in an app's built-in browser to Safari instead of offering Face ID", async () => {
    const userAgent = vi
      .spyOn(navigator, 'userAgent', 'get')
      .mockReturnValue(
        'Mozilla/5.0 (iPhone; CPU iPhone OS 26_5_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) GSA/449.0.0 Mobile/15E148 Safari/604.1',
      );
    api.fetchPasskeyStatus.mockResolvedValue({ required: true, enrolled: false });
    auth.getIdTokenClaims.mockResolvedValue({ __raw: 'id-token', auth_time: Date.now() / 1000 });

    try {
      renderGate();
      expect(
        await screen.findByRole('heading', { name: 'Open CoParent in Safari' }),
      ).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Copy link' })).toBeInTheDocument();
      // No passkey is attempted where the browser would refuse it.
      expect(api.startRegistration).not.toHaveBeenCalled();
      expect(credentials.create).not.toHaveBeenCalled();
    } finally {
      userAgent.mockRestore();
    }
  });
});
