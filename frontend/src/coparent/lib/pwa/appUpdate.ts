/**
 * Whether a newer CoParent has taken over behind the page that is open.
 *
 * The unlock lives in memory, so reloading an open app locks it. The service worker used to
 * reload the page the moment it took over, which made everyone unlock twice after every deploy,
 * and on the first visit. Now nothing reloads by itself while the app is open: the update waits
 * for "Update now", or for the next time the app locks, when a reload costs nothing.
 */
let ready = false;
const listeners = new Set<() => void>();

export function isUpdateReady(): boolean {
  return ready;
}

/** For useSyncExternalStore. */
export function subscribeUpdateReady(listener: () => void): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

function markUpdateReady(): void {
  if (ready) return;
  ready = true;
  listeners.forEach((listener) => listener());
}

export function applyUpdate(): void {
  window.location.reload();
}

/** Watches for a new worker taking over. Returns how to stop. */
export function watchForUpdates(): () => void {
  if (typeof navigator === 'undefined' || !('serviceWorker' in navigator)) return () => undefined;
  const workers = navigator.serviceWorker;
  // On a first visit the worker takes over a page that is already the newest there is.
  let controlled = workers.controller !== null;
  const onChange = () => {
    if (controlled) markUpdateReady();
    controlled = true;
  };
  workers.addEventListener('controllerchange', onChange);
  return () => workers.removeEventListener('controllerchange', onChange);
}
