package com.simonrowe.coparent.shared;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a CoParent endpoint that is not about one family: the caller's own profile, the list of
 * their families, creating one, or accepting an invitation. Each still needs a signed-in caller,
 * and acts only on what that caller owns.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface NoFamilyScope {

  /** Why this endpoint is not family-scoped, for the reader. */
  String value();
}
