/**
 * The invitation someone is part-way through accepting, kept on the device until it is settled.
 *
 * The emailed link carries its token in the URL fragment, and the accept page strips it from the
 * address bar. Before this, the token then lived only in Auth0's `appState`, so any detour lost
 * it: a sign-in that failed and went back to the sign-in page, "Sign out", a second sign-in from
 * the home page. That is what happened on 2026-12-09, and the invitation was never accepted.
 * Keeping it here means every route back into the app can finish joining.
 *
 * Local storage, not session storage: Auth0's redirect and a reopened tab must both see it. It
 * never leaves the device, the token only works for the invited address, and it is cleared as
 * soon as the invitation is accepted or found not to work.
 */
const KEY = 'coparent.pending-invite';
/** An invitation lasts seven days; a stored one older than that cannot still work. */
const MAX_AGE_MS = 8 * 24 * 60 * 60 * 1000;
const TOKEN = /^[A-Za-z0-9-]{8,100}$/;

interface Stored {
  token: string;
  savedAt: number;
}

export function savePendingInvite(token: string): void {
  if (!TOKEN.test(token)) return;
  try {
    localStorage.setItem(KEY, JSON.stringify({ token, savedAt: Date.now() } satisfies Stored));
  } catch {
    // Private browsing with storage off: the fragment and appState still carry it this once.
  }
}

export function pendingInviteToken(): string | null {
  try {
    const raw = localStorage.getItem(KEY);
    if (!raw) return null;
    const stored = JSON.parse(raw) as Partial<Stored>;
    if (
      typeof stored.token !== 'string' ||
      !TOKEN.test(stored.token) ||
      typeof stored.savedAt !== 'number' ||
      Date.now() - stored.savedAt > MAX_AGE_MS
    ) {
      localStorage.removeItem(KEY);
      return null;
    }
    return stored.token;
  } catch {
    return null;
  }
}

export function clearPendingInvite(): void {
  try {
    localStorage.removeItem(KEY);
  } catch {
    // Nothing stored.
  }
}

/** The token in this page's fragment (`#token=…`), if the page was opened from the email. */
export function tokenFromFragment(hash: string): string | null {
  const token = new URLSearchParams(hash.replace(/^#/, '')).get('token');
  return token && TOKEN.test(token) ? token : null;
}

/** The accept link for a token, for copying into another browser. */
export function acceptLink(origin: string, token: string): string {
  return `${origin}/invitations/accept#token=${encodeURIComponent(token)}`;
}
