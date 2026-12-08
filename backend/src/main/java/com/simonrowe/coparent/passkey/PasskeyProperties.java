package com.simonrowe.coparent.passkey;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The passkey lock on CoParent.
 *
 * @param required whether every CoParent request needs an unlock from a passkey. Off unless
 *     switched on, so local stacks and tests behave as before
 * @param idTokenAudience the CoParent Auth0 application's client id. When set, adding a passkey
 *     accepts only an ID token issued to it; when blank, any ID token this tenant issued to the
 *     same person (see {@link RecentSignIn})
 * @param signInWindow how recently the person must have signed in with Auth0 to add a passkey
 * @param unlockLifetime the longest one unlock lasts. The app locks itself sooner: on every
 *     open and after inactivity
 */
@ConfigurationProperties("coparent.passkey")
public record PasskeyProperties(
    @DefaultValue("false") boolean required,
    @DefaultValue("") String idTokenAudience,
    @DefaultValue("10m") Duration signInWindow,
    @DefaultValue("12h") Duration unlockLifetime) {
}
