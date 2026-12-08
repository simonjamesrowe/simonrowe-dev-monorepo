package com.simonrowe.coparent.passkey;

import com.simonrowe.coparent.passkey.PasskeyService.Ceremony;
import com.simonrowe.coparent.passkey.PasskeyService.Status;
import com.simonrowe.coparent.shared.CoparentIdentity;
import com.simonrowe.coparent.shared.NoFamilyScope;
import java.util.Map;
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
 * The passkey lock: adding a passkey on this device and unlocking with one. These are the only
 * CoParent endpoints a locked app may call ({@link PasskeyLockInterceptor}); each still needs a
 * signed-in caller and acts only on that caller's own passkeys.
 */
@RestController
@RequestMapping(PasskeyController.PATH)
public class PasskeyController {

  public static final String PATH = "/api/coparent/passkeys";
  /** Where the app sends its unlock token on every other CoParent request. */
  public static final String UNLOCK_HEADER = "X-CoParent-Unlock";

  private final PasskeyService passkeys;
  private final RecentSignIn recentSignIn;
  private final CoparentIdentity identity;

  public PasskeyController(final PasskeyService passkeys, final RecentSignIn recentSignIn,
      final CoparentIdentity identity) {
    this.passkeys = passkeys;
    this.recentSignIn = recentSignIn;
    this.identity = identity;
  }

  @GetMapping("/status")
  @NoFamilyScope("The caller's own passkey lock")
  public Status status() {
    return passkeys.status(identity.subject());
  }

  @PostMapping(value = "/registration/options", produces = MediaType.APPLICATION_JSON_VALUE)
  @NoFamilyScope("Adds a passkey for the caller, after a recent sign-in")
  public String registrationOptions(@RequestBody final RegistrationStart request) {
    final String subject = identity.subject();
    recentSignIn.require(subject, request == null ? null : request.idToken());
    return ceremony(passkeys.startRegistration(subject, identity.emailOrNull()));
  }

  @PostMapping("/registration")
  @NoFamilyScope("Adds a passkey for the caller")
  public Map<String, String> register(@RequestBody final Answer answer) {
    return Map.of("unlockToken", passkeys.finishRegistration(identity.subject(),
        answer.requestId(), answer.credential()));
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
        answer.requestId(), answer.credential()));
  }

  @DeleteMapping("/unlock")
  @NoFamilyScope("Locks CoParent for the caller")
  public ResponseEntity<Void> lock(
      @RequestHeader(value = UNLOCK_HEADER, required = false) final String token) {
    passkeys.lock(identity.subject(), token);
    return ResponseEntity.noContent().build();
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
