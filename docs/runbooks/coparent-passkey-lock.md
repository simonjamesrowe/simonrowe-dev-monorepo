# CoParent: signing in with a passkey

The first sign-in on a device is through Auth0, and adds a passkey straight away. From then on
the passkey alone opens CoParent, with Face ID, Touch ID, a fingerprint or the device's PIN or
password, every time it is opened. Auth0 is not involved again on that device, so an expired
refresh token, Safari clearing storage, or Auth0 being down no longer asks for a password.

The lock is enforced by the server, not the page: with `coparent.passkey.required` on, every
`/api/coparent/**` request answers `423 coparent_locked` unless it carries a live unlock in
`X-CoParent-Unlock`.

## Passkey sign-in (no Auth0)

- **`POST /api/coparent/passkeys/sign-in/options` and `/sign-in` are public.** The options
  name no person and no passkey, so the device offers whichever passkey it holds for the site;
  the passkey's user handle says who it is. The answer must sign the one-use challenge with user
  verification, exactly as an unlock does. Starting a sign-in is capped at 30 a minute (one
  global bucket: no visitor address reaches the backend), which bounds stored challenges at ~150.
- **The unlock it returns is the whole session.** `PasskeySessionFilter` (after the bearer
  filter, constructed in `SecurityConfig`, deliberately not a bean) signs in a request to
  `/api/coparent/` that has no `Authorization` header but a live unlock, as a stand-in `Jwt`
  holding only the subject and the verified-email claim, so `CoparentIdentity` is unchanged.
  It never applies outside `/api/coparent/` (favourites, playlist and meals still need Auth0),
  and carries no roles. Locking (`DELETE /passkeys/unlock`) revokes it at once; it lives 12h.
- **The email is kept with the passkey**, because a passkey session has no Auth0 token to read
  it from and `/me` refuses a caller without one. It comes from the access token's email claim,
  or the verified `email` of the ID token `RecentSignIn` checked when the passkey was added, and
  every Auth0-signed-in `GET /passkeys/status` refreshes it. Without it, `/me` 401'd, the app
  dropped the session and signed in again in a loop (found while recording the demo).
- **New passkeys are discoverable** (`residentKey: required`). Passkeys on iPhone, Mac and
  Android always are, so ones added before this change sign in too.
- **The browser remembers only a hint** (`coparent.passkey-device` in local storage, no secret)
  so a device with a passkey opens on the lock screen instead of the sign-in page. The sign-in
  page also has "Sign in with a passkey" for a device whose hint was cleared.
- **The app sends no Auth0 token while it holds a passkey session**, so it never asks Auth0 for
  one either.

## How it works

- **Adding a passkey** (`POST /api/coparent/passkeys/registration/options`, then
  `/registration`) needs an Auth0 ID token whose `auth_time` is within
  `coparent.passkey.sign-in-window` (10 minutes). The refresh token alone is not enough: anyone
  holding the phone holds it too. Without a recent sign-in the app sends the person to Auth0 with
  `prompt=login&max_age=0`, then they tap "Set up Face ID". Adding a passkey also unlocks.
  **The sign-in page itself sends `max_age=0`** (`lib/auth/freshSignIn.ts`): otherwise Auth0
  reuses its single sign-on session, whose `auth_time` is days old, and the first sign-in ended
  on "sign in once more". After a fresh sign-in the passkey is offered without a tap where the
  browser allows it (Chrome, Android); Safari needs the tap on the fingerprint button.
  **Auth0 puts `auth_time` in the ID token only when the sign-in asks for a `max_age`**, so every
  CoParent sign-in sends `max_age` (30 days, in `main.tsx`). Without it the first sign-in always
  said "sign in once more".
- **The sign-in callback (`/auth/callback`) is behind the lock too.** It loads the person's
  profile to decide where to send them, which answers 423 until CoParent is unlocked. Left
  outside, every sign-in ended on "We couldn't finish signing you in" (2026-12-08, the day the
  lock shipped). Any new signed-in page that calls the API belongs inside `PasskeyGate`.
- **Unlocking** (`/unlock/options`, then `/unlock`) checks the phone's signature with Yubico's
  `webauthn-server-core`. User verification (Face ID or PIN) is required, never mere presence.
  The relying party is the host of `coparent.app-url` and only that origin may answer.
- **Challenges** (`passkey_challenges`) are one-use and live five minutes. **Unlocks**
  (`passkey_unlocks`) hold the SHA-256 of the token, never the token, and last at most
  `coparent.passkey.unlock-lifetime` (12 hours). Both expire through TTL indexes and neither is
  backed up. **Passkeys** (`passkeys`) hold public keys only and are backed up, so a restore does
  not lock everyone out.
- **The app relocks** on every fresh load, after two minutes in the background (long enough for
  the camera to take a receipt photo), when restored from the back-forward cache, and after the
  idle timeout, which now locks instead of signing out. The unlock is held in memory only.

## Operator steps

1. **Auth0, CoParent application ("Coparent App") → Refresh Token Rotation on, with long
   lifetimes.** Done 2026-12-08: rotation was already on, but with a 5-hour idle and 10-hour
   maximum lifetime, which signs people out daily; both are now the main site's 15 days idle and
   30 days maximum. The Refresh Token grant type is on, and the API allows offline access.
2. Optional: set `COPARENT_PASSKEY_ID_TOKEN_AUDIENCE` in `.env` to the CoParent client id, to
   accept only ID tokens issued to CoParent. Without it any ID token this tenant signed for the
   same person is accepted, which proves the same thing (see `RecentSignIn`).
3. `COPARENT_PASSKEY_REQUIRED` defaults to `true` in prod compose. To switch the lock off in an
   emergency, set it to `false` in `.env` and recreate `backend`.

## When someone is stuck

- **New phone, passkey not synced**: "Set up this device instead" on the lock screen, which asks
  them to sign in again and then adds a passkey on the new phone.
- **Lock screen loops**: their unlock is answering 423. Check `coparent.app-url` matches the
  address in the browser exactly (scheme, host and port), since the origin check rejects
  anything else and the passkey is bound to that host.
- Passkeys cannot be listed or removed in the app yet. To remove one by hand, delete its row from
  `coparent.passkeys` (by `subject`) as a Mongock change unit, per the data-change rule.
