package com.simonrowe.coparent.shared;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Checks a CoParent endpoint's {@link RequiresFamilyPermission} before its arguments are bound.
 * Denies by default: a CoParent handler with neither annotation is refused here as well as at
 * startup.
 *
 * <p>Not a bean, on purpose: {@code @WebMvcTest} slices pick up every {@code HandlerInterceptor}
 * bean but not the repositories this needs. {@code CoparentWebConfiguration} builds it.
 */
public class FamilyPermissionInterceptor implements HandlerInterceptor {

  private final CoparentAccessPolicy access;
  private final FamilyScopeResolver scopes;

  public FamilyPermissionInterceptor(
      final CoparentAccessPolicy access,
      final FamilyScopeResolver scopes) {
    this.access = access;
    this.scopes = scopes;
  }

  @Override
  public boolean preHandle(final HttpServletRequest request, final HttpServletResponse response,
      final Object handler) {
    if (!(handler instanceof HandlerMethod method)
        || !FamilyPermissionCoverage.isCoparent(method)) {
      return true;
    }
    if (method.hasMethodAnnotation(NoFamilyScope.class)) {
      return true;
    }
    final RequiresFamilyPermission required =
        method.getMethodAnnotation(RequiresFamilyPermission.class);
    if (required == null) {
      throw new IllegalStateException(
          "CoParent endpoint without a permission: " + method.getShortLogMessage());
    }
    @SuppressWarnings("unchecked")
    final Map<String, String> variables = (Map<String, String>) request.getAttribute(
        HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
    access.require(scopes.resolve(variables == null ? Map.of() : variables), required.value());
    return true;
  }
}
