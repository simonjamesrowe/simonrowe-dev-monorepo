import { endUnlock } from './passkeyApi';
import { getUnlockToken, setUnlockToken } from './unlock';

/**
 * How long the app may sit in the background before it locks again. Long enough to take a
 * receipt photo (the camera hides the page) without losing a half-filled form; anything longer
 * counts as opening the app again.
 */
export const RELOCK_AFTER_HIDDEN_MS = 2 * 60 * 1000;

/** The query that says whether the lock is on and whether the person has a passkey. */
export const PASSKEY_STATUS_KEY = ['passkey-status'];

/** Locks CoParent now: forgets the unlock here and ends it on the server. */
export function lockApp(): void {
  const token = getUnlockToken();
  if (!token) return;
  setUnlockToken(null);
  endUnlock(token);
}
