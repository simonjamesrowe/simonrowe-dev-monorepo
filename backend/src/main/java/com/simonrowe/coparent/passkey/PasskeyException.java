package com.simonrowe.coparent.passkey;

import org.springframework.http.HttpStatus;

/** A refusal the app acts on, so it carries a stable code as well as a status. */
public class PasskeyException extends RuntimeException {

  /** Adding a passkey needs a recent sign-in with Auth0. */
  public static final String SIGN_IN_AGAIN = "sign_in_again";
  /** The browser's answer did not check out, or its challenge had expired or been used. */
  public static final String PASSKEY_FAILED = "passkey_failed";
  /** Unlocking was asked for by someone with no passkey. */
  public static final String NO_PASSKEY = "no_passkey";
  /** Too many sign-ins were started this minute; the button can be pressed again shortly. */
  public static final String SLOW_DOWN = "slow_down";

  private final HttpStatus status;
  private final String code;

  public PasskeyException(final HttpStatus status, final String code, final String message) {
    super(message);
    this.status = status;
    this.code = code;
  }

  public HttpStatus status() {
    return status;
  }

  public String code() {
    return code;
  }
}
