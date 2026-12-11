package com.simonrowe.coparent.invitation;

import com.simonrowe.coparent.passkey.PasskeyProperties;
import com.simonrowe.coparent.passkey.PasskeyService;
import com.simonrowe.coparent.passkey.RecentSignIn;
import com.simonrowe.coparent.shared.CoparentIdentity;
import org.springframework.stereotype.Component;

/**
 * What accepting an invitation needs, now that it happens before the passkey lock.
 *
 * <p>Accepting used to sit behind the lock, so a new person had to add a passkey before they
 * could join, and where the browser could not add one (the Gmail and Google apps' built-in
 * browsers) they could never join at all (2026-12-09). Accepting is excluded from
 * {@code PasskeyLockInterceptor} instead, and asks for what the lock stands in for: either a live
 * unlock, or an Auth0 sign-in in the last few minutes ({@link RecentSignIn}). A refresh token
 * sitting on someone's phone is therefore still not enough to join a family with, and joining
 * reads nothing: every other request still needs the unlock.
 */
@Component
public class JoinProof {

  private final PasskeyProperties lock;
  private final PasskeyService passkeys;
  private final RecentSignIn recentSignIn;
  private final CoparentIdentity identity;

  public JoinProof(final PasskeyProperties lock, final PasskeyService passkeys,
      final RecentSignIn recentSignIn, final CoparentIdentity identity) {
    this.lock = lock;
    this.passkeys = passkeys;
    this.recentSignIn = recentSignIn;
    this.identity = identity;
  }

  /** Accepting with the emailed link: an unlock or a fresh sign-in, while the lock is on. */
  public void requireForLink(final String unlockToken, final String idToken) {
    if (!lock.required() || passkeys.isUnlocked(identity.subject(), unlockToken)) {
      return;
    }
    recentSignIn.require(identity.subject(), idToken);
  }

  /**
   * Accepting with no link always needs a fresh sign-in, lock or no lock: the link proved the
   * person reads the invited mailbox, and without it only Auth0's verified email can.
   *
   * @return the address Auth0 verified, or null when it has not verified one
   */
  public String verifiedEmail(final String idToken) {
    return recentSignIn.require(identity.subject(), idToken);
  }
}
