package com.simonrowe.migration.changeunits;

import com.simonrowe.coparent.persistence.CoparentMongoOperations;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;

/**
 * Creates CoParent's {@code family_viewers} collection and its indexes (spec 059).
 * {@code auto-index-creation} is off, so the indexes exist only here, and {@code RestoreService}
 * calls {@link #createIndexes} directly because a restore drops the collection and Mongock never
 * re-runs a recorded unit.
 */
@ChangeUnit(id = "create-coparent-viewers", order = "073", author = "simonrowe")
public class V073CreateCoparentViewers {

  public static final String VIEWERS = "family_viewers";

  private static final Logger log = LoggerFactory.getLogger(V073CreateCoparentViewers.class);

  @Execution
  public void execution(final CoparentMongoOperations operations) {
    createIndexes(operations.template());
    log.info("Ensured CoParent family viewers collection and indexes");
  }

  /** Creates the collection when missing and its indexes. */
  public static void createIndexes(final MongoTemplate mongoTemplate) {
    if (!mongoTemplate.collectionExists(VIEWERS)) {
      mongoTemplate.createCollection(VIEWERS);
    }
    // One row per family and email, ever: inviting a removed viewer again reuses their row, and
    // two concurrent invitations of one address cannot make two.
    mongoTemplate.indexOps(VIEWERS).createIndex(new Index()
        .named("idx_coparent_viewer_family_email")
        .on("familyId", Sort.Direction.ASC)
        .on("email", Sort.Direction.ASC)
        .unique());
    // The access check on every request a viewer makes. Partial on a string subject, so the rows
    // of viewers who have not accepted yet (no subject) never collide.
    mongoTemplate.indexOps(VIEWERS).createIndex(new Index()
        .named("idx_coparent_viewer_family_subject")
        .on("familyId", Sort.Direction.ASC)
        .on("auth0Id", Sort.Direction.ASC)
        .unique()
        .partial(PartialIndexFilter.of(new Document("auth0Id", new Document("$type", "string")))));
    // The caller's families: every family a subject views.
    mongoTemplate.indexOps(VIEWERS).createIndex(new Index()
        .named("idx_coparent_viewer_subject_status")
        .on("auth0Id", Sort.Direction.ASC)
        .on("status", Sort.Direction.ASC));
  }

  @RollbackExecution
  public void rollback() {
    // Viewers are invited by parents and exist nowhere else; dropping them would remove access
    // a parent granted, silently. The collection is left in place.
  }
}
