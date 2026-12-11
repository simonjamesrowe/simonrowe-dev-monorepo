import type { InvitationRole } from '../api/client';

export interface InvitationPreview {
  status: 'pending' | 'accepted' | 'expired' | 'canceled';
  familyName: string;
  invitedBy: string | null;
  role: InvitationRole;
  email: string;
  expiresAt: string;
}

export type PreviewResult =
  | { kind: 'found'; preview: InvitationPreview }
  | { kind: 'not-found' }
  | { kind: 'unavailable' };

/**
 * Reads what an invitation link is for, before anyone signs in. A plain fetch, not the API
 * client: the client attaches an Auth0 token when it has one, and a stale one would turn this
 * public request into a 401. A POST so the token is never in a URL a log would keep.
 */
export async function fetchInvitationPreview(token: string): Promise<PreviewResult> {
  try {
    const response = await fetch('/api/coparent/invitations/preview', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ token }),
    });
    if (response.status === 404) return { kind: 'not-found' };
    if (!response.ok) return { kind: 'unavailable' };
    return { kind: 'found', preview: (await response.json()) as InvitationPreview };
  } catch {
    return { kind: 'unavailable' };
  }
}
