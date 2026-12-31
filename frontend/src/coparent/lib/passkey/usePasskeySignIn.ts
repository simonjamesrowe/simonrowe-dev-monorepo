import { useCallback, useEffect, useRef, useState } from 'react';

import { rememberPasskeyOnDevice } from './device';
import { errorCode, finishSignIn, startSignIn, type Ceremony } from './passkeyApi';
import { setUnlockToken } from './unlock';
import { assertionToJson, toRequestOptions } from './webauthn';

let lastSignedInAt = 0;

/**
 * How long a started sign-in is offered before a new one replaces it. The server forgets it after
 * five minutes, and a lock screen is often left up far longer than that: tapping it then asked
 * for Face ID, refused the answer, and asked again.
 */
export const CEREMONY_FRESH_MS = 4 * 60 * 1000;

/**
 * Whether a passkey signed in moments ago. If the lock is back that soon, the server refused the
 * new session, and asking for Face ID by itself again would only go round in a loop.
 */
export function signedInMomentsAgo(): boolean {
  return Date.now() - lastSignedInAt < 30_000;
}

/** Forgets the last sign-in, as signing out does. */
export function forgetRecentSignIn(): void {
  lastSignedInAt = 0;
}

/** What to tell someone when a passkey step fails. */
export function describePasskeyError(error: unknown, action: string): string {
  if (error instanceof DOMException && error.name === 'NotAllowedError') {
    return `${action} was cancelled or timed out. Try again.`;
  }
  const code = errorCode(error);
  if (code === 'passkey_failed') return 'That passkey could not be checked. Try again.';
  if (code === 'slow_down') return 'Too many sign-ins just now. Try again in a minute.';
  return 'Something went wrong. Check your connection and try again.';
}

/**
 * Signs in with whichever passkey this device holds, with no Auth0 session: the phone offers its
 * passkeys for CoParent, Face ID or the PIN picks one, and the server's answer is the session.
 *
 * The options are fetched before any tap ({@link prepare}), because Safari lets a tap start a
 * passkey only if nothing slow happens in between.
 */
export function usePasskeySignIn(onSignedIn?: (token: string) => void) {
  const [ceremony, setCeremony] = useState<Ceremony | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const mounted = useRef(true);
  const startedAt = useRef(0);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  const prepare = useCallback(async (): Promise<Ceremony | null> => {
    try {
      const next = await startSignIn();
      startedAt.current = Date.now();
      if (mounted.current) setCeremony(next);
      return next;
    } catch (failure) {
      if (mounted.current) setError(describePasskeyError(failure, 'Signing in'));
      return null;
    }
  }, []);

  const attempt = useCallback(
    async (current: Ceremony, automatic: boolean) => {
      setBusy(true);
      setError(null);
      try {
        const credential = (await navigator.credentials.get(
          toRequestOptions(current.options),
        )) as PublicKeyCredential | null;
        if (!credential) throw new DOMException('No passkey', 'NotAllowedError');
        const token = await finishSignIn(current.requestId, assertionToJson(credential));
        rememberPasskeyOnDevice();
        lastSignedInAt = Date.now();
        setUnlockToken(token);
        onSignedIn?.(token);
      } catch (failure) {
        // Asking without a tap is refused on iPhones; the button is there for that.
        const quiet = automatic && failure instanceof DOMException;
        if (!quiet && mounted.current) setError(describePasskeyError(failure, 'Face ID'));
        if (mounted.current) {
          setCeremony(null);
          void prepare();
        }
      } finally {
        if (mounted.current) setBusy(false);
      }
    },
    [onSignedIn, prepare],
  );

  useEffect(() => {
    if (!ceremony || busy) return undefined;
    const age = () => Date.now() - startedAt.current;
    const replaceIfOld = () => {
      // In the background nobody can answer it; it is looked at again when they come back.
      if (document.visibilityState === 'hidden' || age() < CEREMONY_FRESH_MS) return;
      setCeremony(null);
      void prepare();
    };
    const timer = window.setTimeout(replaceIfOld, Math.max(0, CEREMONY_FRESH_MS - age()));
    document.addEventListener('visibilitychange', replaceIfOld);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener('visibilitychange', replaceIfOld);
    };
  }, [ceremony, busy, prepare]);

  /** What the button does: asks for the passkey, or starts over if starting had failed. */
  const start = useCallback(() => {
    if (ceremony) {
      void attempt(ceremony, false);
      return;
    }
    setError(null);
    void prepare();
  }, [ceremony, attempt, prepare]);

  // After a failed start (offline, say) the button has to work, or there is no way on but a reload.
  const ready = !busy && (ceremony !== null || error !== null);

  return { busy, error, ready, prepare, attempt, start };
}
