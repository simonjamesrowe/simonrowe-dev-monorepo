/**
 * Browsers built into other apps (Gmail and the Google app, Instagram, Facebook, LinkedIn…).
 *
 * Tapping the invitation in the Gmail app on an iPhone opens it in the Google app's own browser
 * (user agent `GSA/…`), where Face ID cannot be set up for a website: WebAuthn is there, so
 * `passkeysSupported()` says yes, and then creating a passkey fails. Seen on 2026-12-09. Such a
 * browser also keeps its own storage, apart from Safari's, so a person who signs in there is
 * not signed in when they later open CoParent from their home screen. So these are told to move
 * to Safari or Chrome before signing in, rather than after something has failed.
 *
 * Matched on the user agent, the only signal these browsers give. A miss costs what it cost
 * before this existed; a false match costs one extra tap ("Continue here anyway").
 */
const IN_APP = [
  /\bGSA\/\d/, // Google app, which Gmail on iOS opens links in
  /\bFBA[NV]\//, // Facebook
  /\bInstagram\b/,
  /\bLinkedInApp\b/,
  /\bLine\/\d/,
  /\bMicroMessenger\//, // WeChat
  /\bSnapchat\b/,
  /\bTwitter\b/,
  /; wv\)/, // Android WebView
];

export function isInAppBrowser(userAgent: string = navigator.userAgent): boolean {
  return IN_APP.some((pattern) => pattern.test(userAgent));
}

export function isIos(userAgent: string = navigator.userAgent): boolean {
  return /\b(iPhone|iPad|iPod)\b/.test(userAgent);
}

/**
 * A link that opens `url` in Safari from an app's built-in browser on iOS. The scheme is
 * undocumented: it works on iOS 17 and later in most apps, and does nothing where it does not,
 * so the page always offers "Copy link" beside it. Https only.
 */
export function safariUrl(url: string): string | null {
  return url.startsWith('https://') ? `x-safari-https://${url.slice('https://'.length)}` : null;
}

/** The browser to send someone to: Safari on an iPhone or iPad, Chrome elsewhere. */
export function browserName(ua: string = navigator.userAgent): string {
  return isIos(ua) ? 'Safari' : 'Chrome';
}
