import { recordIdleActivity } from '../auth/idleActivity';

/**
 * The unlock CoParent's passkey lock hands out, held in memory only. A reload, closing the app
 * or a long spell in the background forgets it, which is what makes the app ask for Face ID
 * every time it is opened. Never written to storage: anything in storage outlives the lock.
 */
let token: string | null = null;
const listeners = new Set<() => void>();

export function getUnlockToken(): string | null {
  return token;
}

export function setUnlockToken(next: string | null): void {
  if (next === token) return;
  token = next;
  // Unlocking is activity. The idle timer starts from the last activity stored, which after an
  // idle lock, or hours away, is long past the timeout: without this it locked the app again in
  // the same instant, every time, so no number of unlocks ever got anyone in. Before the
  // listeners, because they start the timer.
  if (next !== null) recordIdleActivity();
  listeners.forEach((listener) => listener());
}

/** For useSyncExternalStore. */
export function subscribeUnlock(listener: () => void): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}
