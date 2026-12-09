package com.simonrowe.coparent.passkey;

import com.simonrowe.coparent.config.CoparentProperties;
import com.simonrowe.coparent.passkey.PasskeyService.Session;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Lets a passkey sign-in stand in for Auth0 on CoParent's own API.
 *
 * <p>A CoParent request with no {@code Authorization} header but a live unlock in
 * {@code X-CoParent-Unlock} is signed in as the unlock's owner. The unlock is only ever handed out
 * after a passkey answered a one-use challenge with Face ID or a PIN, it lives at most twelve
 * hours, ending it (locking the app) revokes it at once, and the server keeps only its hash. So
 * once someone has added a passkey, opening CoParent needs the passkey and nothing from Auth0.
 *
 * <p>The person is presented to the rest of CoParent as a {@link Jwt} holding only the subject
 * and the verified-email claim, so {@code CoparentIdentity} and every controller behind it are
 * unchanged. It is never signed or sent anywhere: it exists only for this request.
 *
 * <p>Confined to {@code /api/coparent/}: a CoParent unlock must not become a session for the rest
 * of the site (favourites, playlist, meals). It carries no roles either. Not a bean, because a
 * {@code Filter} bean would also be registered in front of Spring Security, whose context filter
 * would then discard what it set.
 */
public class PasskeySessionFilter extends OncePerRequestFilter {

  static final String API_PREFIX = "/api/coparent/";
  /** The issuer the stand-in token carries, so a log or a debugger can tell it from Auth0's. */
  static final String ISSUER = "coparent-passkey";

  private final ObjectProvider<PasskeyService> passkeys;
  private final ObjectProvider<CoparentProperties> properties;

  public PasskeySessionFilter(final ObjectProvider<PasskeyService> passkeys,
      final ObjectProvider<CoparentProperties> properties) {
    this.passkeys = passkeys;
    this.properties = properties;
  }

  @Override
  protected boolean shouldNotFilter(final HttpServletRequest request) {
    return !request.getRequestURI().startsWith(API_PREFIX)
        || request.getHeader(HttpHeaders.AUTHORIZATION) != null
        || request.getHeader(PasskeyController.UNLOCK_HEADER) == null;
  }

  @Override
  protected void doFilterInternal(final HttpServletRequest request,
      final HttpServletResponse response, final FilterChain chain)
      throws ServletException, IOException {
    final Authentication current = SecurityContextHolder.getContext().getAuthentication();
    final PasskeyService service = passkeys.getIfAvailable();
    final CoparentProperties coparent = properties.getIfAvailable();
    if ((current == null || !current.isAuthenticated()) && service != null && coparent != null) {
      final Optional<Session> session =
          service.session(request.getHeader(PasskeyController.UNLOCK_HEADER));
      session.ifPresent(found -> {
        final SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new JwtAuthenticationToken(
            standIn(found, coparent.auth0EmailClaim()), List.of(), found.subject()));
        SecurityContextHolder.setContext(context);
      });
    }
    chain.doFilter(request, response);
  }

  private static Jwt standIn(final Session session, final String emailClaim) {
    final Instant now = Instant.now();
    final Jwt.Builder token = Jwt.withTokenValue("passkey-session")
        .header("alg", "none")
        .issuer(ISSUER)
        .subject(session.subject())
        .issuedAt(now)
        // The stand-in must not claim to outlive the unlock it stands for.
        .expiresAt(session.expiresAt().isAfter(now) ? session.expiresAt() : now.plusSeconds(1))
        .claim("amr", List.of("passkey"));
    if (session.email() != null && emailClaim != null && !emailClaim.isBlank()) {
      token.claim(emailClaim, session.email());
    }
    return token.build();
  }
}
