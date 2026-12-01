import { useCallback, useEffect, useRef, useState } from 'react';

import { useToast } from '../ui/ToastProvider';

const COPIED_FOR_MS = 2000;

/**
 * Copies text to the clipboard and remembers which button did it for a moment, so that button
 * can say "Copied". Where the clipboard is not available (an insecure origin, an old browser) the
 * parent is told so, with the text, rather than nothing happening.
 */
export function useCopy() {
  const { showToast } = useToast();
  const [copiedKey, setCopiedKey] = useState<string | null>(null);
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);

  const clearTimer = () => {
    if (timer.current) clearTimeout(timer.current);
    timer.current = null;
  };

  // The "Copied" timer must not outlive the page that set it.
  useEffect(() => clearTimer, []);

  const copy = useCallback(async (key: string, text: string) => {
    const clipboard = typeof navigator !== 'undefined' ? navigator.clipboard : undefined;
    try {
      if (!clipboard?.writeText) throw new Error('Clipboard unavailable');
      await clipboard.writeText(text);
    } catch {
      showToast({ variant: 'error', title: "Couldn't copy", description: text });
      return;
    }
    clearTimer();
    setCopiedKey(key);
    timer.current = setTimeout(() => {
      timer.current = null;
      setCopiedKey(null);
    }, COPIED_FOR_MS);
  }, [showToast]);

  return { copiedKey, copy };
}
