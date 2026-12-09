/**
 * Authorization parameters for a sign-in that must really happen now.
 *
 * Adding a passkey needs proof of a sign-in in the last ten minutes (the ID token's `auth_time`,
 * checked by the server's `RecentSignIn`). A plain sign-in reuses Auth0's single sign-on session,
 * whose `auth_time` is when that session began, often days ago, so the first sign-in on a device
 * used to end on "sign in once more". `max_age: 0` makes Auth0 authenticate afresh, so the
 * person can add a passkey straight after their first sign-in, with nothing asked twice.
 */
export const FRESH_SIGN_IN = { max_age: 0 } as const;
