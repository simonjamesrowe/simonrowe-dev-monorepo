export const IDLE_LAST_ACTIVITY_KEY = 'idleTimeout:lastActivity';

/** Counts now as the last time the person did something, so the idle timer starts from here. */
export function recordIdleActivity() {
  try {
    localStorage.setItem(IDLE_LAST_ACTIVITY_KEY, String(Date.now()));
  } catch {
    // Without storage the idle timer counts from when it starts, which is the same moment.
  }
}

export function clearIdleActivity() {
  try {
    localStorage.removeItem(IDLE_LAST_ACTIVITY_KEY);
  } catch {
    // Storage can be unavailable in privacy-restricted browser contexts.
  }
}
