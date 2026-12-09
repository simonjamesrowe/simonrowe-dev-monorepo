package com.simonrowe.coparent.passkey;

import com.simonrowe.coparent.passkey.PasskeyService.Ceremony;
import com.simonrowe.coparent.passkey.PasskeyService.Status;
import com.simonrowe.coparent.shared.CoparentIdentity;
import com.simonrowe.coparent.shared.NoFamilyScope;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The passkey lock: adding a passkey on this device, unlocking with one, and signing in with one.
 * These are the only CoParent endpoints a locked app may call ({@link PasskeyLockInterceptor}).
 * The two sign-in endpoints are public, because signing in is what they are for; every other one
 * needs a signed-in caller and acts only on that caller's own passkeys.
 */
@RestController
@RequestMapping(PasskeyController.PATH)
public class PasskeyController {

  public static final String PATH = "/api/coparent/passkeys";
  /** Where the app sends its unlock token on every other CoParent request. */
  public static final String UNLOCK_HEADER = "X-CoParent-Unlock";
  /** Starting a sign-in stores a challenge, and anyone may ask, so the server caps how many. */
  static final int SIGN_INS_PER_MINUTE = 30;

  private final PasskeyService passkeys;
  private final RecentSignIn recentSignIn;
  private final CoparentIdentity identity;
  // One global bucket, not one per address: no visitor address reaches the backend (pinggy sends
  // none), so a per-address bucket would be one bucket anyway. A challenge lives five minutes, so
  // this bounds the stored challenges at about 150 however hard the endpoint is called.
  private final Bucket signIns = Bucket.builder()
      .addLimit(Bandwidth.builder()
          .capacity(SIGN_INS_PER_MINUTE)
          .refillGreedy(SIGN_INS_PER_MINUTE, Duration.ofMinutes(1))
          .build())
      .build();

  public PasskeyController(final PasskeyService passkeys, final RecentSignIn recentSignIn,
      final CoparentIdentity identity) {
    this.passkeys = passkeys;
    this.recentSignIn = recentSignIn;
    this.identity = identity;
  }

  @GetMapping("/status")
  @NoFamilyScope("The caller's own passkey lock")
  public Status status() {
    // Every Auth0-signed-in open of the app passes here, so a passkey added before its email was
    // recorded picks it up, and a passkey sign-in can name its owner.
    passkeys.rememberEmail(identity.subject(), identity.emailOrNull());
    return passkeys.status(identity.subject());
  }

  @PostMapping(value = "/registration/options", produces = MediaType.APPLICATION_JSON_VALUE)
  @NoFamilyScope("Adds a passkey for the caller, after a recent sign-in")
  public String registrationOptions(@RequestBody final RegistrationStart request) {
    final String subject = identity.subject();
    final String idTokenEmail = recentSignIn.require(subject,
        request == null ? null : request.idToken());
    final String email = identity.emailOrNull();
    return ceremony(passkeys.startRegistration(subject, email != null ? email : idTokenEmail));
  }

  @PostMapping("/registration")
  @NoFamilyScope("Adds a passkey for the caller")
  public Map<String, String> register(@RequestBody final Answer answer) {
    return Map.of("unlockToken", passkeys.finishRegistration(identity.subject(),
        identity.emailOrNull(), answer.requestId(), answer.credential()));
  }

  @PostMapping(value = "/unlock/options", produces = MediaType.APPLICATION_JSON_VALUE)
  @NoFamilyScope("Unlocks CoParent for the caller")
  public String unlockOptions() {
    return ceremony(passkeys.startUnlock(identity.subject()));
  }

  @PostMapping("/unlock")
  @NoFamilyScope("Unlocks CoParent for the caller")
  public Map<String, String> unlock(@RequestBody final Answer answer) {
    return Map.of("unlockToken", passkeys.finishUnlock(identity.subject(),
        identity.emailOrNull(), answer.requestId(), answer.credential()));
  }

  @DeleteMapping("/unlock")
  @NoFamilyScope("Locks CoParent for the caller")
  public ResponseEntity<Void> lock(
      @RequestHeader(value = UNLOCK_HEADER, required = false) final String token) {
    passkeys.lock(identity.subject(), token);
    return ResponseEntity.noContent().build();
  }

  /** Starts signing in with a passkey. Public: nobody is signed in yet. */
  @PostMapping(value = "/sign-in/options", produces = MediaType.APPLICATION_JSON_VALUE)
  @NoFamilyScope("Signs a person in; nobody is known until the passkey answers")
  public String signInOptions() {
    if (!signIns.tryConsume(1)) {
      throw new PasskeyException(HttpStatus.TOO_MANY_REQUESTS, PasskeyException.SLOW_DOWN,
          "Too many sign-ins just now. Try again in a minute.");
    }
    return ceremony(passkeys.startSignIn());
  }

  /** Checks the passkey's answer and returns the session it opens. Public, like the options. */
  @PostMapping("/sign-in")
  @NoFamilyScope("Signs a person in; nobody is known until the passkey answers")
  public Map<String, String> signIn(@RequestBody final Answer answer) {
    return Map.of("unlockToken", passkeys.finishSignIn(answer.requestId(), answer.credential()));
  }

  /** The request id is base64url and the options are the library's own JSON, so no escaping. */
  private static String ceremony(final Ceremony ceremony) {
    return "{\"requestId\":\"%s\",\"options\":%s}"
        .formatted(ceremony.requestId(), ceremony.optionsJson());
  }

  /** The Auth0 ID token that shows when the caller last signed in. */
  public record RegistrationStart(String idToken) {
  }

  /** The browser's answer: the challenge it answers, and the credential as JSON text. */
  public record Answer(String requestId, String credential) {
  }
}
