package com.simonrowe.coparent.passkey;

import java.time.Clock;
import java.time.Instant;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

/**
 * Proves the person signed in with Auth0 a moment ago, before they may add a passkey.
 *
 * <p>The access token cannot: CoParent keeps people signed in with a refresh token, so an access
 * token minted a minute ago may rest on a sign-in from weeks back, and anyone holding the phone
 * holds that refresh token too. The ID token's {@code auth_time} is when the person last typed
 * their password (or used Google), and a refresh keeps it unchanged. So a passkey can be added
 * only within {@code coparent.passkey.sign-in-window} of a real sign-in, which is what stops
 * whoever picks up an unlocked-then-locked phone adding their own face.
 *
 * <p>The audience is checked when {@code coparent.passkey.id-token-audience} is set. When it is
 * not, any ID token this tenant signed for the same subject is accepted: {@code auth_time}
 * belongs to the Auth0 session, not the application, so a fresh one proves the same thing
 * whichever of the site's applications it was issued to. A token without {@code auth_time} is
 * refused, and the app answers by asking for a fresh sign-in.
 */
@Component
public class RecentSignIn {

  private final PasskeyProperties properties;
  private final Clock clock;
  private final Supplier<JwtDecoder> decoders;
  private volatile JwtDecoder decoder;

  @Autowired
  public RecentSignIn(
      final PasskeyProperties properties,
      final Clock clock,
      @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") final String issuer) {
    // Built on first use: fetching the issuer's metadata at startup would make every test
    // context, and a backend starting while Auth0 is unreachable, depend on the network.
    this(properties, clock, () -> JwtDecoders.fromIssuerLocation(issuer));
  }

  RecentSignIn(final PasskeyProperties properties, final Clock clock,
      final Supplier<JwtDecoder> decoders) {
    this.properties = properties;
    this.clock = clock;
    this.decoders = decoders;
  }

  /**
   * Refuses unless {@code idToken} shows that {@code subject} signed in within the window.
   *
   * @return the token's email when Auth0 says it is verified, or null. A passkey sign-in has no
   *     Auth0 token to read the email from later, so it is kept with the passkey, and this is
   *     the one place it is certain to be present: the access token carries CoParent's email
   *     claim only when Auth0 adds it for this application.
   */
  public String require(final String subject, final String idToken) {
    if (idToken == null || idToken.isBlank() || idToken.length() > 8192) {
      throw signInAgain();
    }
    final Jwt token;
    try {
      token = decoder().decode(idToken);
    } catch (JwtException exception) {
      throw signInAgain();
    }
    if (!subject.equals(token.getSubject())) {
      throw signInAgain();
    }
    final String audience = properties.idTokenAudience();
    if (audience != null && !audience.isBlank()
        && (token.getAudience() == null || !token.getAudience().contains(audience))) {
      throw signInAgain();
    }
    final Instant signedIn = authTime(token);
    final Instant now = clock.instant();
    if (signedIn == null || signedIn.isAfter(now.plusSeconds(60))
        || signedIn.isBefore(now.minus(properties.signInWindow()))) {
      throw signInAgain();
    }
    final String email = token.getClaimAsString("email");
    return Boolean.TRUE.equals(token.getClaimAsBoolean("email_verified"))
        && email != null && !email.isBlank() ? email.trim().toLowerCase() : null;
  }

  private static Instant authTime(final Jwt token) {
    final Object value = token.getClaims().get("auth_time");
    if (value instanceof Instant instant) {
      return instant;
    }
    if (value instanceof Number seconds) {
      return Instant.ofEpochSecond(seconds.longValue());
    }
    return null;
  }

  private JwtDecoder decoder() {
    JwtDecoder current = decoder;
    if (current == null) {
      synchronized (this) {
        current = decoder;
        if (current == null) {
          current = decoders.get();
          decoder = current;
        }
      }
    }
    return current;
  }

  private static PasskeyException signInAgain() {
    return new PasskeyException(HttpStatus.FORBIDDEN, PasskeyException.SIGN_IN_AGAIN,
        "Sign in again to add a passkey");
  }
}
