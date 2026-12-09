import type { InternalAxiosRequestConfig } from 'axios';
import { describe, expect, it, vi } from 'vitest';

import { getUnlockToken, setUnlockToken } from '../passkey/unlock';

import { apiClient, setTokenGetter } from './client';

interface AdapterCapture {
  authorization?: string;
}

async function runWithCapturedAdapter(capture: AdapterCapture) {
  const originalAdapter = apiClient.defaults.adapter;

  apiClient.defaults.adapter = async (config: InternalAxiosRequestConfig) => {
    capture.authorization = (config.headers as Record<string, string> | undefined)?.Authorization;
    return {
      data: { ok: true },
      status: 200,
      statusText: 'OK',
      headers: {},
      config,
    };
  };

  try {
    await apiClient.get('/test-endpoint');
  } finally {
    apiClient.defaults.adapter = originalAdapter;
  }
}

describe('api client interceptors', () => {
  it('adds Authorization header when token is available', async () => {
    setTokenGetter(async () => 'token-123');

    const capture: AdapterCapture = {};
    await runWithCapturedAdapter(capture);

    expect(capture.authorization).toBe('Bearer token-123');
  });

  it('handles missing token gracefully', async () => {
    setTokenGetter(async () => '');

    const capture: AdapterCapture = {};
    await runWithCapturedAdapter(capture);

    expect(capture.authorization).toBeUndefined();
  });

  it('continues request when token getter throws', async () => {
    const consoleErrorSpy = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    setTokenGetter(async () => {
      throw new Error('token error');
    });

    const capture: AdapterCapture = {};
    await runWithCapturedAdapter(capture);

    expect(capture.authorization).toBeUndefined();
    expect(consoleErrorSpy).toHaveBeenCalled();

    consoleErrorSpy.mockRestore();
  });
});

describe('passkey unlock', () => {
  async function call(status: number, onRequest?: (unlock?: string) => void) {
    const originalAdapter = apiClient.defaults.adapter;
    apiClient.defaults.adapter = async (config: InternalAxiosRequestConfig) => {
      onRequest?.((config.headers as Record<string, string>)['X-CoParent-Unlock']);
      const response = { data: { code: 'coparent_locked' }, status, statusText: '', headers: {}, config };
      if (status >= 400) {
        throw Object.assign(new Error('refused'), { config, response, isAxiosError: true });
      }
      return response;
    };
    try {
      await apiClient.get('/families').catch(() => undefined);
    } finally {
      apiClient.defaults.adapter = originalAdapter;
    }
  }

  it('sends the unlock with every request', async () => {
    setTokenGetter(async () => 'token');
    setUnlockToken('unlock-1');
    let sent: string | undefined;
    await call(200, (unlock) => {
      sent = unlock;
    });
    expect(sent).toBe('unlock-1');
    setUnlockToken(null);
  });

  it('signs in with the passkey session alone, never asking Auth0 for a token', async () => {
    const auth0 = vi.fn(async () => 'auth0-token');
    setTokenGetter(auth0);
    setUnlockToken('session-1');
    const originalAdapter = apiClient.defaults.adapter;
    let headers: Record<string, string> = {};
    apiClient.defaults.adapter = async (config: InternalAxiosRequestConfig) => {
      headers = config.headers as Record<string, string>;
      return { data: {}, status: 200, statusText: '', headers: {}, config };
    };
    try {
      await apiClient.get('/families');
    } finally {
      apiClient.defaults.adapter = originalAdapter;
      setUnlockToken(null);
    }
    expect(headers['X-CoParent-Unlock']).toBe('session-1');
    expect(headers.Authorization).toBeUndefined();
    expect(auth0).not.toHaveBeenCalled();
  });

  it('forgets a passkey session the server no longer knows (401)', async () => {
    setUnlockToken('expired');
    await call(401);
    expect(getUnlockToken()).toBeNull();
  });

  it('forgets the unlock the server calls locked, so the lock screen comes back', async () => {
    setUnlockToken('unlock-2');
    await call(423);
    expect(getUnlockToken()).toBeNull();
  });

  it('keeps a newer unlock when a request made with an older one comes back locked', async () => {
    setUnlockToken('old');
    await call(423, () => setUnlockToken('new'));
    expect(getUnlockToken()).toBe('new');
    setUnlockToken(null);
  });
});
