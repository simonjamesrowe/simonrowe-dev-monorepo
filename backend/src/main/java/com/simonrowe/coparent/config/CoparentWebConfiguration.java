package com.simonrowe.coparent.config;

import com.simonrowe.coparent.shared.CoparentAccessPolicy;
import com.simonrowe.coparent.shared.FamilyPermissionInterceptor;
import com.simonrowe.coparent.shared.FamilyScopeResolver;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Puts the family permission check in front of every CoParent endpoint.
 *
 * <p>The collaborators are optional only because {@code @WebMvcTest} slices load every
 * {@code WebMvcConfigurer} without the CoParent services; those slices hold no CoParent
 * controller. In the application both are always present, and
 * {@code FamilyPermissionCoverage} refuses to start if the interceptor is not registered.
 */
@Configuration
public class CoparentWebConfiguration implements WebMvcConfigurer {

  private final ObjectProvider<CoparentAccessPolicy> access;
  private final ObjectProvider<FamilyScopeResolver> scopes;
  private volatile boolean registered;

  public CoparentWebConfiguration(
      final ObjectProvider<CoparentAccessPolicy> access,
      final ObjectProvider<FamilyScopeResolver> scopes) {
    this.access = access;
    this.scopes = scopes;
  }

  @Override
  public void addInterceptors(final InterceptorRegistry registry) {
    final CoparentAccessPolicy policy = access.getIfAvailable();
    final FamilyScopeResolver resolver = scopes.getIfAvailable();
    if (policy != null && resolver != null) {
      registry.addInterceptor(new FamilyPermissionInterceptor(policy, resolver))
          .addPathPatterns("/api/coparent/**");
      registered = true;
    }
  }

  /** Whether the permission check is in place. */
  public boolean registered() {
    return registered;
  }
}
