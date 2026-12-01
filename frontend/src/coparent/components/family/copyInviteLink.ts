import { useCallback, useEffect, useRef, useState } from 'react';

import type { InvitationLink } from '../../lib/api/client';
import { apiErrorMessage } from '../../lib/api/errorMessage';

/** What is copied: the link, and the one email address it works for. */
export function inviteMessage(link: InvitationLink): string {
  return [
    `Here's your invitation to join our family on CoParent: ${link.url}`,
    `Sign in, or create your account, with ${link.email}. The link only works for that email address.`,
  ].join('\n\n');
}

export type CopyState =
  | { kind: 'idle' }
  | { kind: 'copied'; link: InvitationLink }
  | { kind: 'manual'; link: InvitationLink }
  | { kind: 'error'; message: string };

/**
 * Writes text that is still being fetched to the clipboard. Safari only allows a clipboard
 * write inside the click itself, and the link arrives after a request, so where the browser
 * supports it the write starts now with the text promised later (`ClipboardItem` takes a
 * promise). Elsewhere it falls back to `writeText` once the text is in.
 */
async function copyWhenReady(text: Promise<string>): Promise<void> {
  if (typeof ClipboardItem !== 'undefined' && navigator.clipboard?.write) {
    await navigator.clipboard.write([
      new ClipboardItem({
        'text/plain': text.then((value) => new Blob([value], { type: 'text/plain' })),
      }),
    ]);
    return;
  }
  if (navigator.clipboard?.writeText) {
    await navigator.clipboard.writeText(await text);
    return;
  }
  throw new Error('No clipboard available');
}

/**
 * Copies a pending invitation's link with a note naming the email address it is for. If the
 * browser will not write to the clipboard, the state turns `manual` and the message is shown
 * to copy by hand, so the link is never lost to a refused permission.
 */
export function useCopyInviteLink(getLink: () => Promise<InvitationLink>) {
  const [state, setState] = useState<CopyState>({ kind: 'idle' });
  const [pending, setPending] = useState(false);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  const copy = useCallback(async () => {
    setPending(true);
    const linkPromise = getLink();
    const copying = copyWhenReady(linkPromise.then(inviteMessage));
    let link: InvitationLink;
    try {
      link = await linkPromise;
    } catch (error) {
      // The clipboard write fails with it; that rejection says nothing new.
      copying.catch(() => undefined);
      if (mounted.current) {
        setState({ kind: 'error', message: apiErrorMessage(error, 'The link could not be fetched. Try again.') });
        setPending(false);
      }
      return;
    }
    let copied = true;
    try {
      await copying;
    } catch {
      copied = false;
    }
    if (mounted.current) {
      setState({ kind: copied ? 'copied' : 'manual', link });
      setPending(false);
    }
  }, [getLink]);

  const dismiss = useCallback(() => setState({ kind: 'idle' }), []);

  return { copy, pending, state, dismiss };
}
