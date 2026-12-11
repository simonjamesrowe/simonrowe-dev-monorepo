import { afterEach, describe, expect, it, vi } from 'vitest';

import { browserName, isInAppBrowser, isIos, safariUrl } from './inAppBrowser';
import {
  acceptLink,
  clearPendingInvite,
  pendingInviteToken,
  savePendingInvite,
  tokenFromFragment,
} from './pendingInvite';

const TOKEN = '3f1c2a9e-7b4d-4c1a-9e2f-0a1b2c3d4e5f';

// The user agent the Google app sent on 2026-12-09, opening the invitation from Gmail on iOS.
const GOOGLE_APP_IOS =
  'Mozilla/5.0 (iPhone; CPU iPhone OS 26_5_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) GSA/449.0.0 Mobile/15E148 Safari/604.1';
const SAFARI_IOS =
  'Mozilla/5.0 (iPhone; CPU iPhone OS 26_5_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.5 Mobile/15E148 Safari/604.1';
const CHROME_ANDROID =
  'Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36';
const ANDROID_WEBVIEW =
  'Mozilla/5.0 (Linux; Android 15; Pixel 9; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/140.0.0.0 Mobile Safari/537.36';
const INSTAGRAM_IOS = `${SAFARI_IOS} Instagram 350.0.0.0`;

describe('pending invitation', () => {
  afterEach(() => {
    clearPendingInvite();
    vi.useRealTimers();
  });

  it('keeps the token until it is cleared', () => {
    savePendingInvite(TOKEN);
    expect(pendingInviteToken()).toBe(TOKEN);
    clearPendingInvite();
    expect(pendingInviteToken()).toBeNull();
  });

  it('forgets a token older than any invitation can last', () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-01T10:00:00Z'));
    savePendingInvite(TOKEN);
    vi.setSystemTime(new Date('2026-12-08T10:00:00Z'));
    expect(pendingInviteToken()).toBe(TOKEN);
    vi.setSystemTime(new Date('2026-12-09T10:00:01Z'));
    expect(pendingInviteToken()).toBeNull();
    expect(localStorage.getItem('coparent.pending-invite')).toBeNull();
  });

  it('stores nothing that is not shaped like a token', () => {
    savePendingInvite('<script>');
    expect(pendingInviteToken()).toBeNull();
    localStorage.setItem('coparent.pending-invite', '{"token":"x y","savedAt":1}');
    expect(pendingInviteToken()).toBeNull();
    localStorage.setItem('coparent.pending-invite', 'not json');
    expect(pendingInviteToken()).toBeNull();
  });

  it('reads the token from the email link fragment', () => {
    expect(tokenFromFragment(`#token=${TOKEN}`)).toBe(TOKEN);
    expect(tokenFromFragment('')).toBeNull();
    expect(tokenFromFragment('#token=')).toBeNull();
    expect(tokenFromFragment('#token=a%20b%20c%20d%20e')).toBeNull();
  });

  it('builds the link the email carries, for copying into another browser', () => {
    expect(acceptLink('https://coparents.simonrowe.dev', TOKEN)).toBe(
      `https://coparents.simonrowe.dev/invitations/accept#token=${TOKEN}`,
    );
    expect(tokenFromFragment(new URL(acceptLink('https://x.test', TOKEN)).hash)).toBe(TOKEN);
  });
});

describe('in-app browsers', () => {
  it.each([
    ['the Google app (Gmail on iOS)', GOOGLE_APP_IOS],
    ['Instagram', INSTAGRAM_IOS],
    ['an Android WebView', ANDROID_WEBVIEW],
  ])('recognises %s', (_name, ua) => {
    expect(isInAppBrowser(ua)).toBe(true);
  });

  it.each([
    ['Safari', SAFARI_IOS],
    ['Chrome on Android', CHROME_ANDROID],
  ])('leaves %s alone', (_name, ua) => {
    expect(isInAppBrowser(ua)).toBe(false);
  });

  it('sends iPhones to Safari and everything else to Chrome', () => {
    expect(isIos(GOOGLE_APP_IOS)).toBe(true);
    expect(browserName(GOOGLE_APP_IOS)).toBe('Safari');
    expect(isIos(CHROME_ANDROID)).toBe(false);
    expect(browserName(CHROME_ANDROID)).toBe('Chrome');
  });

  it('makes a Safari link only from an https address', () => {
    expect(safariUrl('https://coparents.simonrowe.dev/a#token=b')).toBe(
      'x-safari-https://coparents.simonrowe.dev/a#token=b',
    );
    expect(safariUrl('http://localhost:5173/')).toBeNull();
    expect(safariUrl('javascript:alert(1)')).toBeNull();
  });
});
