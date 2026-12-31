import { apiClient } from '../api/client';

export const UNLOCK_HEADER = 'X-CoParent-Unlock';

export interface PasskeyStatus {
  /** Whether CoParent needs an unlock at all. */
  required: boolean;
  /** Whether the signed-in person has added a passkey yet. */
  enrolled: boolean;
}

/** A started registration or unlock: the challenge's id and the options for the browser. */
export interface Ceremony {
  requestId: string;
  options: Record<string, unknown>;
}

export async function fetchPasskeyStatus(): Promise<PasskeyStatus> {
  return (await apiClient.get<PasskeyStatus>('/passkeys/status')).data;
}

export async function startRegistration(idToken: string): Promise<Ceremony> {
  return (await apiClient.post<Ceremony>('/passkeys/registration/options', { idToken })).data;
}

export async function finishRegistration(requestId: string, credential: string): Promise<string> {
  return (
    await apiClient.post<{ unlockToken: string }>('/passkeys/registration', {
      requestId,
      credential,
    })
  ).data.unlockToken;
}

export async function startUnlock(): Promise<Ceremony> {
  return (await apiClient.post<Ceremony>('/passkeys/unlock/options')).data;
}

export async function finishUnlock(requestId: string, credential: string): Promise<string> {
  return (
    await apiClient.post<{ unlockToken: string }>('/passkeys/unlock', { requestId, credential })
  ).data.unlockToken;
}

/** Starts signing in with whichever passkey this device holds. Needs no Auth0 session. */
export async function startSignIn(): Promise<Ceremony> {
  return (await apiClient.post<Ceremony>('/passkeys/sign-in/options')).data;
}

/** Signs in with the passkey's answer; the unlock returned is the whole CoParent session. */
export async function finishSignIn(requestId: string, credential: string): Promise<string> {
  return (
    await apiClient.post<{ unlockToken: string }>('/passkeys/sign-in', { requestId, credential })
  ).data.unlockToken;
}

/**
 * Ends an unlock on the server too, so it stops working before it expires. Best effort, and
 * `keepalive`, because signing out or updating leaves the page straight after this.
 */
export function endUnlock(token: string): void {
  void fetch('/api/coparent/passkeys/unlock', {
    method: 'DELETE',
    headers: { [UNLOCK_HEADER]: token },
    keepalive: true,
  }).catch(() => undefined);
}

/** The error code the server answered with, if any. */
export function errorCode(error: unknown): string | undefined {
  const data = (error as { response?: { data?: { code?: unknown } } })?.response?.data;
  return typeof data?.code === 'string' ? data.code : undefined;
}
