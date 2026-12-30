package com.simonrowe.migration.changeunits;

import com.simonrowe.brainwave.BrainwaveMongo;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

/**
 * Creates the collections and indexes for maths in Brainwave. A restore calls
 * {@link #createIndexes} too, for the reason given in {@link V076CreateBrainwave}.
 */
@ChangeUnit(id = "create-brainwave-maths", order = "077", author = "simonrowe")
public class V077CreateBrainwaveMaths {

  public static final List<String> COLLECTIONS =
      List.of("maths_rounds", "maths_attempts", "maths_skills");

  private static final Logger LOG = LoggerFactory.getLogger(V077CreateBrainwaveMaths.class);

  @Execution
  public void execution(final BrainwaveMongo mongo) {
    createIndexes(mongo.template());
    LOG.info("Ensured Brainwave maths collections and indexes");
  }

  /** Creates the collections when missing and their indexes. */
  public static void createIndexes(final MongoTemplate mongo) {
    for (final String collection : COLLECTIONS) {
      if (!mongo.collectionExists(collection)) {
        mongo.createCollection(collection);
      }
    }
    mongo.indexOps("maths_attempts").createIndex(new Index()
        .named("idx_brainwave_maths_attempt_child_day")
        .on("childId", Sort.Direction.ASC).on("day", Sort.Direction.ASC));
    mongo.indexOps("maths_attempts").createIndex(new Index()
        .named("idx_brainwave_maths_attempt_child_round")
        .on("childId", Sort.Direction.ASC).on("roundId", Sort.Direction.ASC));
    mongo.indexOps("maths_skills").createIndex(new Index()
        .named("idx_brainwave_maths_skill_child").on("childId", Sort.Direction.ASC));
  }

  @RollbackExecution
  public void rollback() {
    // A child's progress exists nowhere else; dropping it would lose their work.
  }
}
