package com.simonrowe.coparent.invitation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.simonrowe.coparent.passkey.PasskeyException;
import com.simonrowe.coparent.passkey.PasskeyProperties;
import com.simonrowe.coparent.passkey.PasskeyService;
import com.simonrowe.coparent.passkey.RecentSignIn;
import com.simonrowe.coparent.shared.CoparentIdentity;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * The lock flag and the two proofs in every combination, including the asymmetric ones: a
 * check that read only one of them would pass the both-on and both-off cases.
 */
class JoinProofTest {

  private final PasskeyService passkeys = mock(PasskeyService.class);
  private final RecentSignIn recentSignIn = mock(RecentSignIn.class);
  private final CoparentIdentity identity = mock(CoparentIdentity.class);

  @BeforeEach
  void signedIn() {
    when(identity.subject()).thenReturn("auth0|kate");
  }

  @Test
  void lockOffNeedsNothing() {
    stale();

    proof(false).requireForLink(null, null);

    verify(recentSignIn, never()).require(anyString(), any());
  }

  @Test
  void lockOnAndUnlockedNeedsNoFreshSignIn() {
    stale();
    when(passkeys.isUnlocked("auth0|kate", "unlock")).thenReturn(true);

    proof(true).requireForLink("unlock", null);
  }

  @Test
  void lockOnAndLockedButFreshlySignedInJoins() {
    proof(true).requireForLink(null, "fresh-id-token");

    verify(recentSignIn).require("auth0|kate", "fresh-id-token");
  }

  @Test
  void lockOnLockedAndStaleIsRefused() {
    stale();

    assertThatThrownBy(() -> proof(true).requireForLink("someone-elses", "old"))
        .isInstanceOf(PasskeyException.class);
  }

  @Test
  void withoutLinkFreshSignInIsNeededEvenWhenLockIsOff() {
    when(recentSignIn.require("auth0|kate", "fresh")).thenReturn("kate@example.com");

    assertThat(proof(false).verifiedEmail("fresh")).isEqualTo("kate@example.com");

    stale();
    assertThatThrownBy(() -> proof(false).verifiedEmail("old"))
        .isInstanceOf(PasskeyException.class);
  }

  private void stale() {
    doThrow(new PasskeyException(HttpStatus.FORBIDDEN, PasskeyException.SIGN_IN_AGAIN, "again"))
        .when(recentSignIn).require(anyString(), any());
  }

  private JoinProof proof(final boolean required) {
    return new JoinProof(new PasskeyProperties(required, "", Duration.ofMinutes(10),
        Duration.ofHours(12)), passkeys, recentSignIn, identity);
  }
}
