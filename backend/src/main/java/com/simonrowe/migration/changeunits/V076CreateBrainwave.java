package com.simonrowe.migration.changeunits;

import com.simonrowe.brainwave.BrainwaveMongo;
import com.simonrowe.brainwave.WordBook;
import com.simonrowe.brainwave.WordLibrary;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

/**
 * Creates Brainwave's collections and indexes and loads the statutory spelling lists.
 * {@code auto-index-creation} is off, so the indexes exist only here, and {@code RestoreService}
 * calls {@link #createIndexes} directly because a restore drops the collections and Mongock never
 * re-runs a recorded unit.
 */
@ChangeUnit(id = "create-brainwave", order = "076", author = "simonrowe")
public class V076CreateBrainwave {

  public static final List<String> COLLECTIONS = List.of("families", "children", "words",
      "word_sets", "rounds", "attempts", "stickers", "points", "removals", "sessions",
      "voice_usage");

  private static final Logger LOG = LoggerFactory.getLogger(V076CreateBrainwave.class);

  @Execution
  public void execution(final BrainwaveMongo mongo, final WordBook book) {
    createIndexes(mongo.template());
    WordLibrary.seed(mongo.template(), book, Instant.now());
    LOG.info("Ensured Brainwave collections, indexes and statutory words");
  }

  /** Creates the collections when missing and their indexes. */
  public static void createIndexes(final MongoTemplate mongo) {
    for (final String collection : COLLECTIONS) {
      if (!mongo.collectionExists(collection)) {
        mongo.createCollection(collection);
      }
    }
    // One family a grown-up: opening the app in two tabs at once must not make two.
    index(mongo, "families", new Index().named("idx_brainwave_family_owner")
        .on("ownerSubject", Sort.Direction.ASC).unique());
    index(mongo, "children", new Index().named("idx_brainwave_child_family")
        .on("familyId", Sort.Direction.ASC));
    index(mongo, "words", new Index().named("idx_brainwave_word_band_source")
        .on("band", Sort.Direction.ASC).on("source", Sort.Direction.ASC));
    index(mongo, "word_sets", new Index().named("idx_brainwave_set_child_added")
        .on("childId", Sort.Direction.ASC).on("addedAt", Sort.Direction.DESC));
    index(mongo, "attempts", new Index().named("idx_brainwave_attempt_child_day")
        .on("childId", Sort.Direction.ASC).on("day", Sort.Direction.ASC));
    index(mongo, "attempts", new Index().named("idx_brainwave_attempt_child_round")
        .on("childId", Sort.Direction.ASC).on("roundId", Sort.Direction.ASC));
    index(mongo, "stickers", new Index().named("idx_brainwave_sticker_child")
        .on("childId", Sort.Direction.ASC));
    index(mongo, "points", new Index().named("idx_brainwave_points_child_week")
        .on("childId", Sort.Direction.ASC).on("week", Sort.Direction.ASC));
    index(mongo, "sessions", new Index().named("idx_brainwave_session_family")
        .on("familyId", Sort.Direction.ASC));
    // Every read checks the expiry too, because Mongo's own clean-up runs once a minute.
    index(mongo, "sessions", new Index().named("idx_brainwave_session_expiry")
        .on("expiresAt", Sort.Direction.ASC).expire(0, TimeUnit.SECONDS));
  }

  private static void index(final MongoTemplate mongo, final String collection,
      final Index index) {
    mongo.indexOps(collection).createIndex(index);
  }

  @RollbackExecution
  public void rollback() {
    // Albums and points exist nowhere else; dropping them would lose the children's work.
  }
}
