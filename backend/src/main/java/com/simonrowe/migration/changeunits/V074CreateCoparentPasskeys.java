package com.simonrowe.migration.changeunits;

import com.simonrowe.coparent.persistence.CoparentMongoOperations;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

/**
 * Creates the collections behind CoParent's passkey lock: the passkeys themselves, the one-use
 * challenges a registration or unlock is checked against, and the unlock sessions.
 * {@code auto-index-creation} is off, so the indexes exist only here, and {@code RestoreService}
 * calls {@link #createIndexes} directly because a restore drops the collections and Mongock never
 * re-runs a recorded unit.
 */
@ChangeUnit(id = "create-coparent-passkeys", order = "074", author = "simonrowe")
public class V074CreateCoparentPasskeys {

  public static final String PASSKEYS = "passkeys";
  public static final String CHALLENGES = "passkey_challenges";
  public static final String UNLOCKS = "passkey_unlocks";

  private static final Logger log = LoggerFactory.getLogger(V074CreateCoparentPasskeys.class);

  @Execution
  public void execution(final CoparentMongoOperations operations) {
    createIndexes(operations.template());
    log.info("Ensured CoParent passkey collections and indexes");
  }

  /** Creates the collections when missing and their indexes. */
  public static void createIndexes(final MongoTemplate mongoTemplate) {
    for (final String collection : new String[] {PASSKEYS, CHALLENGES, UNLOCKS}) {
      if (!mongoTemplate.collectionExists(collection)) {
        mongoTemplate.createCollection(collection);
      }
    }
    // An unlock names a credential, not a person: one credential is one row, so it can never
    // be read back as belonging to two people.
    mongoTemplate.indexOps(PASSKEYS).createIndex(new Index()
        .named("idx_coparent_passkey_credential")
        .on("credentialId", Sort.Direction.ASC)
        .unique());
    mongoTemplate.indexOps(PASSKEYS).createIndex(new Index()
        .named("idx_coparent_passkey_subject")
        .on("subject", Sort.Direction.ASC));
    mongoTemplate.indexOps(PASSKEYS).createIndex(new Index()
        .named("idx_coparent_passkey_user_handle")
        .on("userHandle", Sort.Direction.ASC));
    // Challenges and unlock sessions carry their own expiry; Mongo removes them after it. Every
    // read also checks the expiry, because the TTL monitor runs only once a minute.
    mongoTemplate.indexOps(CHALLENGES).createIndex(new Index()
        .named("idx_coparent_passkey_challenge_expiry")
        .on("expiresAt", Sort.Direction.ASC)
        .expire(0, TimeUnit.SECONDS));
    mongoTemplate.indexOps(UNLOCKS).createIndex(new Index()
        .named("idx_coparent_passkey_unlock_expiry")
        .on("expiresAt", Sort.Direction.ASC)
        .expire(0, TimeUnit.SECONDS));
  }

  @RollbackExecution
  public void rollback() {
    // Passkeys are made on people's phones and exist nowhere else; dropping them would lock
    // every parent out until they set one up again. The collections are left in place.
  }
}
