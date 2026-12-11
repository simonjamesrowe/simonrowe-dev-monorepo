package com.simonrowe.coparent.config;

import com.simonrowe.coparent.passkey.PasskeyController;
import com.simonrowe.coparent.passkey.PasskeyLockInterceptor;
import com.simonrowe.coparent.passkey.PasskeyProperties;
import com.simonrowe.coparent.passkey.PasskeyService;
import com.simonrowe.coparent.shared.CoparentAccessPolicy;
import com.simonrowe.coparent.shared.FamilyPermissionInterceptor;
import com.simonrowe.coparent.shared.FamilyScopeResolver;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Puts the passkey lock, then the family permission check, in front of every CoParent endpoint.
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
  private final ObjectProvider<PasskeyService> passkeys;
  private final ObjectProvider<PasskeyProperties> passkeyProperties;
  private volatile boolean registered;

  public CoparentWebConfiguration(
      final ObjectProvider<CoparentAccessPolicy> access,
      final ObjectProvider<FamilyScopeResolver> scopes,
      final ObjectProvider<PasskeyService> passkeys,
      final ObjectProvider<PasskeyProperties> passkeyProperties) {
    this.access = access;
    this.scopes = scopes;
    this.passkeys = passkeys;
    this.passkeyProperties = passkeyProperties;
  }

  @Override
  public void addInterceptors(final InterceptorRegistry registry) {
    final CoparentAccessPolicy policy = access.getIfAvailable();
    final FamilyScopeResolver resolver = scopes.getIfAvailable();
    final PasskeyService passkeyService = passkeys.getIfAvailable();
    final PasskeyProperties lock = passkeyProperties.getIfAvailable();
    if (passkeyService != null && lock != null) {
      // Registered first, so it runs first: a locked request is told it is locked.
      registry.addInterceptor(new PasskeyLockInterceptor(passkeyService, lock))
          .addPathPatterns("/api/coparent/**")
          // Joining is outside the lock so a new person joins before adding a passkey; it asks
          // for an unlock or a fresh sign-in itself (JoinProof). The preview is public.
          .excludePathPatterns(PasskeyController.PATH + "/**", "/api/coparent/client-errors",
              "/api/coparent/invitations/accept", "/api/coparent/invitations/preview");
    }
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
