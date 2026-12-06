package com.simonrowe.coparent.shared;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The permission a CoParent endpoint needs in the family it is about. Checked by
 * {@link FamilyPermissionInterceptor} before the request body is read, so a refused caller gets
 * 403 and never a validation error.
 *
 * <p>Every CoParent handler carries this or {@link NoFamilyScope}; the application refuses to
 * start otherwise ({@link FamilyPermissionCoverage}). The service the handler calls checks again,
 * because services are also reached from Quick add, and because they filter what a member sees.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresFamilyPermission {

  FamilyPermission value();
}
