package com.simonrowe.migration.changeunits;

import com.simonrowe.brainwave.BrainwaveMongo;
import com.simonrowe.brainwave.StoryBook;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

/**
 * Creates the collections and indexes for reading in Brainwave and loads the first stories, all
 * waiting for {@link com.simonrowe.brainwave.StoryJudge} to check them. A restore calls {@link
 * #createIndexes} too, for the reason given in {@link V076CreateBrainwave}.
 */
@ChangeUnit(id = "create-brainwave-reading", order = "078", author = "simonrowe")
public class V078CreateBrainwaveReading {

  public static final List<String> COLLECTIONS =
      List.of("stories", "reading_rounds", "reading_attempts");

  private static final Logger LOG = LoggerFactory.getLogger(V078CreateBrainwaveReading.class);

  @Execution
  public void execution(final BrainwaveMongo mongo) {
    createIndexes(mongo.template());
    StoryBook.seed(mongo.template(), Instant.now());
    LOG.info("Ensured Brainwave reading collections, indexes and stories");
  }

  /** Creates the collections when missing and their indexes. */
  public static void createIndexes(final MongoTemplate mongo) {
    for (final String collection : COLLECTIONS) {
      if (!mongo.collectionExists(collection)) {
        mongo.createCollection(collection);
      }
    }
    mongo.indexOps("stories").createIndex(new Index().named("idx_brainwave_story_band_status")
        .on("band", Sort.Direction.ASC).on("status", Sort.Direction.ASC));
    mongo.indexOps("reading_attempts").createIndex(new Index()
        .named("idx_brainwave_reading_attempt_child_at")
        .on("childId", Sort.Direction.ASC).on("at", Sort.Direction.ASC));
  }

  @RollbackExecution
  public void rollback() {
    // A child's progress exists nowhere else; dropping it would lose their work.
  }
}
