package com.simonrowe.brainwave;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Turns a play token into a signed-in laptop or child, on {@code /api/brainwave/play/} alone.
 *
 * <p>Confined to that prefix so a token on a child's laptop is worth nothing against the
 * grown-ups' pages or the rest of the site, and it grants only Brainwave's own two roles. Not a
 * bean, because a {@code Filter} bean would also run ahead of Spring Security, whose context
 * filter would then discard what it set.
 */
public class PlaySessionFilter extends OncePerRequestFilter {

  static final String PREFIX = "/api/brainwave/play/";
  static final String HEADER = "X-Brainwave-Session";

  private final ObjectProvider<PlaySessions> sessions;

  public PlaySessionFilter(final ObjectProvider<PlaySessions> sessions) {
    this.sessions = sessions;
  }

  @Override
  protected boolean shouldNotFilter(final HttpServletRequest request) {
    return !request.getRequestURI().startsWith(PREFIX)
        || request.getHeader(HttpHeaders.AUTHORIZATION) != null
        || request.getHeader(HEADER) == null;
  }

  @Override
  protected void doFilterInternal(final HttpServletRequest request,
      final HttpServletResponse response, final FilterChain chain)
      throws ServletException, IOException {
    final PlaySessions service = sessions.getIfAvailable();
    if (service != null) {
      service.find(request.getHeader(HEADER)).ifPresent(player -> {
        final SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new PreAuthenticatedAuthenticationToken(player, null,
            List.of(new SimpleGrantedAuthority("ROLE_" + player.role()))));
        SecurityContextHolder.setContext(context);
      });
    }
    chain.doFilter(request, response);
  }
}
