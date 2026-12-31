/**
 * Registers CoParent's service worker, and says when a newer version has taken over.
 */

import { useEffect, useSyncExternalStore } from 'react';

import { applyUpdate, isUpdateReady, subscribeUpdateReady } from './appUpdate';

export function useServiceWorker() {
  const updateAvailable = useSyncExternalStore(subscribeUpdateReady, isUpdateReady);

  useEffect(() => {
    if (
      typeof window === 'undefined' ||
      !('serviceWorker' in navigator) ||
      window.location.origin !== import.meta.env.VITE_COPARENT_CANONICAL_ORIGIN ||
      import.meta.env.DEV
    ) {
      return;
    }
    navigator.serviceWorker.register('/coparent-sw.js').catch((error) => {
      console.error('Service worker registration failed:', error);
    });
  }, []);

  return { updateAvailable, applyUpdate };
}
