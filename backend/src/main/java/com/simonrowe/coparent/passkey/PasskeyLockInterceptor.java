package com.simonrowe.coparent.passkey;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Refuses every CoParent request from a locked app with 423, while the lock is on.
 *
 * <p>Signing in is what proves who someone is; this proves the person holding the phone is them.
 * Staying signed in for weeks is safe only because nothing can be read or changed without an
 * unlock, and an unlock needs the phone's Face ID or PIN. Someone with no passkey yet is locked
 * too: they can add one (which needs a fresh sign-in) and nothing else.
 *
 * <p>Registered for {@code /api/coparent/**} minus the passkey endpoints, ahead of the family
 * permission check, so a locked request is told it is locked rather than refused for a family.
 * Not a bean, for the same reason as {@code FamilyPermissionInterceptor}.
 */
public class PasskeyLockInterceptor implements HandlerInterceptor {

  static final String LOCKED_BODY =
      "{\"code\":\"coparent_locked\",\"message\":\"Unlock CoParent to continue\"}";

  private final PasskeyService passkeys;
  private final PasskeyProperties properties;

  public PasskeyLockInterceptor(final PasskeyService passkeys,
      final PasskeyProperties properties) {
    this.passkeys = passkeys;
    this.properties = properties;
  }

  @Override
  public boolean preHandle(final HttpServletRequest request, final HttpServletResponse response,
      final Object handler) throws IOException {
    if (!properties.required()) {
      return true;
    }
    final Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
      // Spring Security has already refused anonymous callers on these paths; anything public
      // here (the crash report) is excluded from this interceptor by path.
      return true;
    }
    if (passkeys.isUnlocked(jwt.getSubject(),
        request.getHeader(PasskeyController.UNLOCK_HEADER))) {
      return true;
    }
    response.setStatus(423);
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.getWriter().write(LOCKED_BODY);
    return false;
  }
}
