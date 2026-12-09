package com.simonrowe.coparent.passkey;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import com.simonrowe.migration.changeunits.V074CreateCoparentPasskeys;
import com.yubico.webauthn.CredentialRepository;
import com.yubico.webauthn.RegisteredCredential;
import com.yubico.webauthn.data.ByteArray;
import com.yubico.webauthn.data.PublicKeyCredentialDescriptor;
import com.yubico.webauthn.data.exception.Base64UrlException;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * The passkeys people have added, in the shape the WebAuthn library asks for. A passkey's
 * "username" is the person's Auth0 subject. Only public keys are kept: nothing here can be used
 * to unlock anything.
 */
@Component
public class PasskeyStore implements CredentialRepository {

  private final MongoTemplate mongo;

  public PasskeyStore(@Qualifier("coparentMongoTemplate") final MongoTemplate mongo) {
    this.mongo = mongo;
  }

  /** Whether the person has added at least one passkey. */
  public boolean hasPasskey(final String subject) {
    return mongo.exists(query(where("subject").is(subject)), V074CreateCoparentPasskeys.PASSKEYS);
  }

  /**
   * Saves a passkey a registration has just verified, with the person's verified email: signing
   * in with the passkey later has no Auth0 token to read it from.
   */
  public void save(final String subject, final String email, final ByteArray userHandle,
      final ByteArray credentialId, final ByteArray publicKeyCose, final long signatureCount,
      final Instant now) {
    mongo.insert(new Document("subject", subject)
        .append("email", email)
        .append("userHandle", userHandle.getBase64Url())
        .append("credentialId", credentialId.getBase64Url())
        .append("publicKeyCose", publicKeyCose.getBase64Url())
        .append("signatureCount", signatureCount)
        .append("createdAt", Date.from(now))
        .append("lastUsedAt", Date.from(now)), V074CreateCoparentPasskeys.PASSKEYS);
  }

  /** Records an unlock with a passkey. */
  public void used(final ByteArray credentialId, final long signatureCount, final Instant now) {
    mongo.updateFirst(query(where("credentialId").is(credentialId.getBase64Url())),
        new Update().set("signatureCount", signatureCount).set("lastUsedAt", Date.from(now)),
        V074CreateCoparentPasskeys.PASSKEYS);
  }

  /** The verified email last seen for this person, or null when none was ever recorded. */
  public String email(final String subject) {
    final Document row = mongo.findOne(query(where("subject").is(subject)
        .and("email").ne(null)), Document.class, V074CreateCoparentPasskeys.PASSKEYS);
    return row == null ? null : row.getString("email");
  }

  /** Keeps the email current when the person is seen through Auth0 again. */
  public void rememberEmail(final String subject, final String email) {
    if (email == null || email.isBlank()) {
      return;
    }
    final String normalised = email.trim().toLowerCase();
    // Only rows that differ, so the status check on every open writes nothing most of the time.
    mongo.updateMulti(query(where("subject").is(subject).and("email").ne(normalised)),
        new Update().set("email", normalised), V074CreateCoparentPasskeys.PASSKEYS);
  }

  @Override
  public Set<PublicKeyCredentialDescriptor> getCredentialIdsForUsername(final String subject) {
    final Set<PublicKeyCredentialDescriptor> ids = new LinkedHashSet<>();
    for (final Document row : rows(query(where("subject").is(subject)))) {
      ids.add(PublicKeyCredentialDescriptor.builder()
          .id(bytes(row.getString("credentialId"))).build());
    }
    return ids;
  }

  @Override
  public Optional<ByteArray> getUserHandleForUsername(final String subject) {
    return rows(query(where("subject").is(subject)).limit(1)).stream()
        .findFirst()
        .map(row -> bytes(row.getString("userHandle")));
  }

  @Override
  public Optional<String> getUsernameForUserHandle(final ByteArray userHandle) {
    return rows(query(where("userHandle").is(userHandle.getBase64Url())).limit(1)).stream()
        .findFirst()
        .map(row -> row.getString("subject"));
  }

  @Override
  public Optional<RegisteredCredential> lookup(final ByteArray credentialId,
      final ByteArray userHandle) {
    return rows(query(where("credentialId").is(credentialId.getBase64Url())
        .and("userHandle").is(userHandle.getBase64Url()))).stream()
        .findFirst()
        .map(PasskeyStore::credential);
  }

  @Override
  public Set<RegisteredCredential> lookupAll(final ByteArray credentialId) {
    final Set<RegisteredCredential> found = new LinkedHashSet<>();
    rows(query(where("credentialId").is(credentialId.getBase64Url())))
        .forEach(row -> found.add(credential(row)));
    return found;
  }

  private List<Document> rows(final org.springframework.data.mongodb.core.query.Query query) {
    return mongo.find(query, Document.class, V074CreateCoparentPasskeys.PASSKEYS);
  }

  private static RegisteredCredential credential(final Document row) {
    final Number count = row.get("signatureCount", Number.class);
    return RegisteredCredential.builder()
        .credentialId(bytes(row.getString("credentialId")))
        .userHandle(bytes(row.getString("userHandle")))
        .publicKeyCose(bytes(row.getString("publicKeyCose")))
        .signatureCount(count == null ? 0 : count.longValue())
        .build();
  }

  private static ByteArray bytes(final String base64Url) {
    try {
      return ByteArray.fromBase64Url(base64Url);
    } catch (Base64UrlException exception) {
      throw new IllegalStateException("A stored passkey is not valid base64url", exception);
    }
  }
}
