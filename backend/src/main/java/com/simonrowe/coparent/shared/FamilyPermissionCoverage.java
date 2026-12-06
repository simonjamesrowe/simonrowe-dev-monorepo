package com.simonrowe.coparent.shared;

import com.simonrowe.coparent.config.CoparentWebConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Refuses to start the application while any CoParent endpoint has not declared who may call
 * it. A forgotten {@link RequiresFamilyPermission} cannot ship: it fails every test context and
 * every boot, naming the endpoint.
 */
@Component
public class FamilyPermissionCoverage implements SmartInitializingSingleton {

  private static final String PACKAGE = "com.simonrowe.coparent.";
  // Path variables are names: letters only, so this cannot backtrack.
  private static final Pattern VARIABLE = Pattern.compile("\\{([A-Za-z]++)[^}]*+}");

  private final RequestMappingHandlerMapping mappings;
  private final FamilyScopeResolver scopes;
  private final CoparentWebConfiguration web;

  public FamilyPermissionCoverage(
      @Qualifier("requestMappingHandlerMapping") final RequestMappingHandlerMapping mappings,
      final FamilyScopeResolver scopes,
      final CoparentWebConfiguration web) {
    this.mappings = mappings;
    this.scopes = scopes;
    this.web = web;
  }

  /** Whether a handler belongs to CoParent. */
  static boolean isCoparent(final HandlerMethod method) {
    return method.getBeanType().getName().startsWith(PACKAGE);
  }

  @Override
  public void afterSingletonsInstantiated() {
    final List<String> problems = new ArrayList<>(problems());
    if (!web.registered()) {
      problems.add("the family permission interceptor is not registered");
    }
    if (!problems.isEmpty()) {
      final String list = String.join("\n  ", problems);
      throw new IllegalStateException(
          "CoParent endpoints must declare a permission:%n  %s".formatted(list));
    }
  }

  /** Every CoParent endpoint that does not say who may call it, or names no family. */
  public List<String> problems() {
    final Set<String> resolvable = scopes.resolvableVariables();
    final List<String> problems = new ArrayList<>();
    mappings.getHandlerMethods().forEach((info, method) -> {
      if (!isCoparent(method)) {
        return;
      }
      final boolean scoped = method.hasMethodAnnotation(RequiresFamilyPermission.class);
      final boolean unscoped = method.hasMethodAnnotation(NoFamilyScope.class);
      if (scoped == unscoped) {
        problems.add(describe(info, method) + (scoped
            ? " has both @RequiresFamilyPermission and @NoFamilyScope"
            : " has neither @RequiresFamilyPermission nor @NoFamilyScope"));
      } else if (scoped && variables(info).stream().noneMatch(resolvable::contains)) {
        problems.add(describe(info, method) + " names no family the interceptor can resolve");
      }
    });
    return problems;
  }

  private static List<String> variables(final RequestMappingInfo info) {
    final List<String> names = new ArrayList<>();
    for (final String pattern : info.getPatternValues()) {
      final Matcher matcher = VARIABLE.matcher(pattern);
      while (matcher.find()) {
        names.add(matcher.group(1));
      }
    }
    return names;
  }

  private static String describe(final RequestMappingInfo info, final HandlerMethod method) {
    return "%s %s (%s)".formatted(info.getMethodsCondition().getMethods(),
        info.getPatternValues(), method.getShortLogMessage());
  }
}
