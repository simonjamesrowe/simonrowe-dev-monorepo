package com.simonrowe.coparent.passkey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;

/** Adding a passkey needs proof of a sign-in within the window, by the same person. */
class RecentSignInTest {

  private static final Instant NOW = Instant.parse("2026-12-08T09:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  @Test
  void acceptsSignInFromFewMinutesAgo() {
    assertThatCode(() -> check("", token("auth0|alice", NOW.minusSeconds(240), "app")))
        .doesNotThrowAnyException();
  }

  @Test
  void refusesSignInOlderThanWindowEvenWhenTokenIsFresh() {
    assertRefused("", token("auth0|alice", NOW.minus(Duration.ofDays(9)), "app"));
  }

  @Test
  void refusesTokenWithNoSignInTime() {
    assertRefused("", Jwt.withTokenValue("t").header("alg", "RS256").subject("auth0|alice")
        .audience(List.of("app")).build());
  }

  @Test
  void refusesSomeoneElsesSignIn() {
    assertRefused("", token("auth0|bob", NOW.minusSeconds(60), "app"));
  }

  @Test
  void refusesTokenForAnotherApplicationWhenAudienceIsPinned() {
    assertRefused("coparent-client", token("auth0|alice", NOW.minusSeconds(60), "other-client"));
    assertThatCode(() -> check("coparent-client",
        token("auth0|alice", NOW.minusSeconds(60), "coparent-client")))
        .doesNotThrowAnyException();
  }

  @Test
  void refusesTokenTheIssuerDidNotSignOrNoTokenAtAll() {
    final RecentSignIn signIn = new RecentSignIn(properties(""), CLOCK, () -> value -> {
      throw new BadJwtException("bad signature");
    });
    assertThatThrownBy(() -> signIn.require("auth0|alice", "forged"))
        .isInstanceOf(PasskeyException.class);
    assertThatThrownBy(() -> signIn.require("auth0|alice", null))
        .isInstanceOf(PasskeyException.class);
  }

  @Test
  void returnsTheEmailOnlyWhenAuth0SaysItIsVerified() {
    final Jwt verified = Jwt.withTokenValue("t").header("alg", "RS256").subject("auth0|alice")
        .audience(List.of("app"))
        .claims(claims -> claims.putAll(Map.of("auth_time", NOW.minusSeconds(30).getEpochSecond(),
            "email", " Alice@Example.com ", "email_verified", true)))
        .build();
    final Jwt unverified = Jwt.withTokenValue("t").header("alg", "RS256").subject("auth0|alice")
        .audience(List.of("app"))
        .claims(claims -> claims.putAll(Map.of("auth_time", NOW.minusSeconds(30).getEpochSecond(),
            "email", "alice@example.com", "email_verified", false)))
        .build();

    assertThat(require(verified)).isEqualTo("alice@example.com");
    assertThat(require(unverified)).isNull();
  }

  private static String require(final Jwt token) {
    return new RecentSignIn(properties(""), CLOCK, () -> value -> token)
        .require("auth0|alice", "raw");
  }

  private static void assertRefused(final String audience, final Jwt token) {
    assertThatThrownBy(() -> check(audience, token))
        .isInstanceOfSatisfying(PasskeyException.class, refusal ->
            org.assertj.core.api.Assertions.assertThat(refusal.code())
                .isEqualTo(PasskeyException.SIGN_IN_AGAIN));
  }

  private static void check(final String audience, final Jwt token) {
    new RecentSignIn(properties(audience), CLOCK, () -> value -> token)
        .require("auth0|alice", "raw");
  }

  private static PasskeyProperties properties(final String audience) {
    return new PasskeyProperties(true, audience, Duration.ofMinutes(10), Duration.ofHours(12));
  }

  private static Jwt token(final String subject, final Instant signedIn, final String audience) {
    return Jwt.withTokenValue("t").header("alg", "RS256").subject(subject)
        .audience(List.of(audience))
        .claims(claims -> claims.putAll(Map.of("auth_time", signedIn.getEpochSecond())))
        .build();
  }
}
