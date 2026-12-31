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
 * Creates the collections and indexes for the other grown-ups let in to the children's game, for
 * what they say about it, and for what they say to the children. A restore calls
 * {@link #createIndexes} too, for the reason given in {@link V076CreateBrainwave}.
 */
@ChangeUnit(id = "create-brainwave-helpers", order = "081", author = "simonrowe")
public class V081CreateBrainwaveHelpers {

  public static final List<String> COLLECTIONS = List.of("helpers", "feedback", "praise");
  private static final Logger LOG = LoggerFactory.getLogger(V081CreateBrainwaveHelpers.class);

  @Execution
  public void execution(final BrainwaveMongo mongo) {
    createIndexes(mongo.template());
    LOG.info("Ensured Brainwave helper, feedback and praise collections and indexes");
  }

  /** Creates the collections when missing and their indexes. */
  public static void createIndexes(final MongoTemplate mongo) {
    for (final String collection : COLLECTIONS) {
      if (!mongo.collectionExists(collection)) {
        mongo.createCollection(collection);
      }
    }
    // Signing in finds a helper by address alone, so an address may be on one row only.
    mongo.indexOps("helpers").createIndex(new Index().named("idx_brainwave_helper_email")
        .on("email", Sort.Direction.ASC).unique());
    mongo.indexOps("helpers").createIndex(new Index().named("idx_brainwave_helper_family")
        .on("familyId", Sort.Direction.ASC));
    mongo.indexOps("feedback").createIndex(new Index().named("idx_brainwave_feedback_family_at")
        .on("familyId", Sort.Direction.ASC).on("at", Sort.Direction.DESC));
    mongo.indexOps("praise").createIndex(new Index().named("idx_brainwave_praise_child_sent")
        .on("childId", Sort.Direction.ASC).on("sentAt", Sort.Direction.DESC));
  }

  @RollbackExecution
  public void rollback() {
    // Dropping them would shut the other grown-ups out, and lose what everyone said.
  }
}
