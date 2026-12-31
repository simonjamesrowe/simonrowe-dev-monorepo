package com.simonrowe.brainwave;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Lets only the owner and their helpers reach the grown-ups' pages, and keeps the owner's own
 * jobs to the owner. Spring Security has already checked that somebody is signed in.
 *
 * <p>The service is optional only because {@code @WebMvcTest} slices load every
 * {@code WebMvcConfigurer} without it. A handler that takes the {@link GrownUp} answers 400 if
 * the check has not run, and {@code BrainwaveApiTest} calls every address as a stranger.
 */
@Configuration
public class BrainwaveWebConfiguration implements WebMvcConfigurer {

  private final ObjectProvider<GrownUps> grownUps;

  public BrainwaveWebConfiguration(final ObjectProvider<GrownUps> grownUps) {
    this.grownUps = grownUps;
  }

  @Override
  public void addInterceptors(final InterceptorRegistry registry) {
    final GrownUps found = grownUps.getIfAvailable();
    if (found != null) {
      registry.addInterceptor(new Check(found)).addPathPatterns("/api/brainwave/family/**");
    }
  }

  private record Check(GrownUps grownUps) implements HandlerInterceptor {

    @Override
    public boolean preHandle(final HttpServletRequest request, final HttpServletResponse response,
        final Object handler) {
      if (!(SecurityContextHolder.getContext().getAuthentication()
          instanceof JwtAuthenticationToken signedIn)) {
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Sign in first");
      }
      final GrownUp grownUp = grownUps.find(signedIn);
      if (!grownUp.owner() && handler instanceof HandlerMethod method
          && method.hasMethodAnnotation(OwnerOnly.class)) {
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
            "Only the person who set the game up can do that.");
      }
      request.setAttribute(GrownUp.ATTRIBUTE, grownUp);
      return true;
    }
  }
}
