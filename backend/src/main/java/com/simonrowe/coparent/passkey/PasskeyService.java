package com.simonrowe.coparent.passkey;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.simonrowe.coparent.config.CoparentProperties;
import com.simonrowe.migration.changeunits.V074CreateCoparentPasskeys;
import com.yubico.webauthn.AssertionRequest;
import com.yubico.webauthn.AssertionResult;
import com.yubico.webauthn.FinishAssertionOptions;
import com.yubico.webauthn.FinishRegistrationOptions;
import com.yubico.webauthn.RegistrationResult;
import com.yubico.webauthn.RelyingParty;
import com.yubico.webauthn.StartAssertionOptions;
import com.yubico.webauthn.StartRegistrationOptions;
import com.yubico.webauthn.data.AuthenticatorSelectionCriteria;
import com.yubico.webauthn.data.ByteArray;
import com.yubico.webauthn.data.PublicKeyCredential;
import com.yubico.webauthn.data.PublicKeyCredentialCreationOptions;
import com.yubico.webauthn.data.RelyingPartyIdentity;
import com.yubico.webauthn.data.ResidentKeyRequirement;
import com.yubico.webauthn.data.UserIdentity;
import com.yubico.webauthn.data.UserVerificationRequirement;
import com.yubico.webauthn.exception.AssertionFailedException;
import com.yubico.webauthn.exception.RegistrationFailedException;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.Set;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Adds passkeys and unlocks CoParent with them.
 *
 * <p>Every check that matters is made here, on the server: the browser only relays what the
 * phone signed. A registration or an unlock is two requests; the first stores a one-use challenge
 * for five minutes, and the second consumes it, so an answer cannot be replayed. Both require
 * user verification (Face ID, a fingerprint or the device PIN), never mere presence.
 *
 * <p>An unlock gives the app a random token, kept in its memory only. The server stores the
 * token's SHA-256, never the token, so a database read hands nobody an unlock.
 */
@Service
public class PasskeyService {

  static final Duration CHALLENGE_LIFETIME = Duration.ofMinutes(5);
  private static final long CEREMONY_TIMEOUT_MS = 120_000;
  private static final int MAX_CREDENTIAL_JSON = 32_768;

  private final PasskeyStore store;
  private final MongoTemplate mongo;
  private final PasskeyProperties properties;
  private final Clock clock;
  private final RelyingParty relyingParty;
  private final SecureRandom random = new SecureRandom();

  public PasskeyService(
      final PasskeyStore store,
      @Qualifier("coparentMongoTemplate") final MongoTemplate mongo,
      final PasskeyProperties properties,
      final CoparentProperties coparent,
      final Clock clock) {
    this.store = store;
    this.mongo = mongo;
    this.properties = properties;
    this.clock = clock;
    final URI app = URI.create(coparent.appUrl());
    final String origin = app.getScheme() + "://" + app.getHost()
        + (app.getPort() < 0 ? "" : ":" + app.getPort());
    // The relying party is the app's own host (coparents.simonrowe.dev), and only its origin may
    // answer: a passkey made here cannot be used by any other site, this one's subdomains
    // included.
    this.relyingParty = RelyingParty.builder()
        .identity(RelyingPartyIdentity.builder().id(app.getHost()).name("CoParent").build())
        .credentialRepository(store)
        .origins(Set.of(origin))
        .clock(clock)
        .build();
  }

  /** Whether the lock is on, and whether this person has a passkey yet. */
  public Status status(final String subject) {
    return new Status(properties.required(), store.hasPasskey(subject));
  }

  /** Whether {@code token} is a live unlock for {@code subject}. */
  public boolean isUnlocked(final String subject, final String token) {
    if (token == null || token.isBlank() || token.length() > 128) {
      return false;
    }
    return mongo.exists(query(where("_id").is(hash(token)).and("subject").is(subject)
        .and("expiresAt").gt(Date.from(clock.instant()))), V074CreateCoparentPasskeys.UNLOCKS);
  }

  /** Ends an unlock early, when the app locks itself. */
  public void lock(final String subject, final String token) {
    if (token == null || token.isBlank() || token.length() > 128) {
      return;
    }
    mongo.remove(query(where("_id").is(hash(token)).and("subject").is(subject)),
        V074CreateCoparentPasskeys.UNLOCKS);
  }

  /**
   * Starts adding a passkey on this device. The caller must already have checked a recent
   * sign-in ({@link RecentSignIn}).
   */
  public Ceremony startRegistration(final String subject, final String name) {
    final ByteArray userHandle = store.getUserHandleForUsername(subject)
        .orElseGet(() -> new ByteArray(randomBytes(32)));
    final String label = name == null || name.isBlank() ? "CoParent" : name;
    final PublicKeyCredentialCreationOptions options = relyingParty.startRegistration(
        StartRegistrationOptions.builder()
            .user(UserIdentity.builder().name(label).displayName(label).id(userHandle).build())
            .authenticatorSelection(AuthenticatorSelectionCriteria.builder()
                .residentKey(ResidentKeyRequirement.PREFERRED)
                .userVerification(UserVerificationRequirement.REQUIRED)
                .build())
            .timeout(CEREMONY_TIMEOUT_MS)
            .build());
    try {
      final String requestId = saveChallenge(subject, Kind.REGISTER, options.toJson());
      return new Ceremony(requestId, options.toCredentialsCreateJson());
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Could not write passkey options", exception);
    }
  }

  /** Checks the phone's new passkey, keeps it, and unlocks the app. */
  public String finishRegistration(final String subject, final String requestId,
      final String credentialJson) {
    final String stored = takeChallenge(subject, Kind.REGISTER, requestId);
    try {
      final PublicKeyCredentialCreationOptions request =
          PublicKeyCredentialCreationOptions.fromJson(stored);
      final RegistrationResult result = relyingParty.finishRegistration(
          FinishRegistrationOptions.builder()
              .request(request)
              .response(PublicKeyCredential.parseRegistrationResponseJson(
                  bounded(credentialJson)))
              .build());
      if (!result.isUserVerified()) {
        throw failed();
      }
      store.save(subject, request.getUser().getId(), result.getKeyId().getId(),
          result.getPublicKeyCose(), result.getSignatureCount(), clock.instant());
      return openUnlock(subject);
    } catch (RegistrationFailedException | IOException exception) {
      throw failed();
    } catch (org.springframework.dao.DuplicateKeyException exception) {
      // The same passkey sent twice: the first one is kept and this answer is refused.
      throw failed();
    }
  }

  /** Starts an unlock with any of this person's passkeys. */
  public Ceremony startUnlock(final String subject) {
    if (!store.hasPasskey(subject)) {
      throw new PasskeyException(HttpStatus.CONFLICT, PasskeyException.NO_PASSKEY,
          "There is no passkey to unlock with");
    }
    final AssertionRequest request = relyingParty.startAssertion(StartAssertionOptions.builder()
        .username(subject)
        .userVerification(UserVerificationRequirement.REQUIRED)
        .timeout(CEREMONY_TIMEOUT_MS)
        .build());
    try {
      final String requestId = saveChallenge(subject, Kind.UNLOCK, request.toJson());
      return new Ceremony(requestId, request.toCredentialsGetJson());
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Could not write passkey options", exception);
    }
  }

  /** Checks the phone's signature and unlocks the app. */
  public String finishUnlock(final String subject, final String requestId,
      final String credentialJson) {
    final String stored = takeChallenge(subject, Kind.UNLOCK, requestId);
    try {
      final AssertionResult result = relyingParty.finishAssertion(FinishAssertionOptions.builder()
          .request(AssertionRequest.fromJson(stored))
          .response(PublicKeyCredential.parseAssertionResponseJson(bounded(credentialJson)))
          .build());
      // The request named this person, so the library has already refused anyone else's
      // passkey; the subject is compared again here so that never rests on one check.
      if (!result.isSuccess() || !result.isUserVerified()
          || !subject.equals(result.getUsername())) {
        throw failed();
      }
      store.used(result.getCredential().getCredentialId(), result.getSignatureCount(),
          clock.instant());
      return openUnlock(subject);
    } catch (AssertionFailedException | IOException exception) {
      throw failed();
    }
  }

  private String openUnlock(final String subject) {
    final String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(32));
    mongo.insert(new Document("_id", hash(token))
        .append("subject", subject)
        .append("expiresAt", Date.from(clock.instant().plus(properties.unlockLifetime()))),
        V074CreateCoparentPasskeys.UNLOCKS);
    return token;
  }

  private String saveChallenge(final String subject, final Kind kind, final String request) {
    final String requestId =
        Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(24));
    mongo.insert(new Document("_id", requestId)
        .append("subject", subject)
        .append("kind", kind.name())
        .append("request", request)
        .append("expiresAt", Date.from(clock.instant().plus(CHALLENGE_LIFETIME))),
        V074CreateCoparentPasskeys.CHALLENGES);
    return requestId;
  }

  /** Removes and returns a live challenge of this person's, so it can be answered once only. */
  private String takeChallenge(final String subject, final Kind kind, final String requestId) {
    if (requestId == null || requestId.isBlank() || requestId.length() > 64) {
      throw failed();
    }
    final Document challenge = mongo.findAndRemove(query(where("_id").is(requestId)
        .and("subject").is(subject)
        .and("kind").is(kind.name())
        .and("expiresAt").gt(Date.from(clock.instant()))), Document.class,
        V074CreateCoparentPasskeys.CHALLENGES);
    if (challenge == null) {
      throw failed();
    }
    return challenge.getString("request");
  }

  private static String bounded(final String credentialJson) {
    if (credentialJson == null || credentialJson.isBlank()
        || credentialJson.length() > MAX_CREDENTIAL_JSON) {
      throw failed();
    }
    return credentialJson;
  }

  private byte[] randomBytes(final int length) {
    final byte[] bytes = new byte[length];
    random.nextBytes(bytes);
    return bytes;
  }

  static String hash(final String token) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
          .digest(token.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is unavailable", exception);
    }
  }

  private static PasskeyException failed() {
    return new PasskeyException(HttpStatus.BAD_REQUEST, PasskeyException.PASSKEY_FAILED,
        "The passkey could not be checked. Try again.");
  }

  private enum Kind {
    REGISTER,
    UNLOCK
  }

  /** Whether the lock is on and whether the caller has a passkey. */
  public record Status(boolean required, boolean enrolled) {
  }

  /** A started registration or unlock: its id and the options to hand to the browser. */
  public record Ceremony(String requestId, String optionsJson) {
  }
}
