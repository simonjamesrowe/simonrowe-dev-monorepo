import { Check, Copy, ExternalLink } from 'lucide-react';
import { useState } from 'react';

import { browserName, isIos, safariUrl } from '../../lib/invitations/inAppBrowser';

/**
 * Leaving an app's built-in browser (Gmail, the Google app, Instagram and the like), where
 * CoParent cannot add a passkey or keep anyone signed in.
 *
 * "Open in Safari" uses `x-safari-https://`, which iOS does not document and which did nothing
 * on iOS 16, so Copy link is always offered beside it; elsewhere Copy link is the only way out.
 */
export function OpenInBrowserActions({ link }: { link: string }) {
  const [copied, setCopied] = useState(false);
  const safari = isIos() ? safariUrl(link) : null;
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(link);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  };
  return (
    <>
      <div className="coparent-join__actions">
        {safari && (
          <a className="coparent-join__button" href={safari}>
            <ExternalLink aria-hidden="true" /> Open in Safari
          </a>
        )}
        <button
          type="button"
          className={`coparent-join__button${safari ? ' coparent-join__button--quiet' : ''}`}
          onClick={() => void copy()}
        >
          {copied ? <Check aria-hidden="true" /> : <Copy aria-hidden="true" />}
          {copied ? 'Link copied' : 'Copy link'}
        </button>
      </div>
      <p className="coparent-join__small" role="status">
        {copied
          ? `Now open ${browserName()}, tap the address bar, and paste.`
          : `Or use this app's menu (⋯ or the share button) and choose “Open in ${isIos() ? 'Safari' : 'browser'}”.`}
      </p>
    </>
  );
}
