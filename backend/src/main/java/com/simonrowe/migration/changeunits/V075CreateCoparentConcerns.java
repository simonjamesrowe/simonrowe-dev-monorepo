package com.simonrowe.migration.changeunits;

import com.simonrowe.coparent.model.Concern;
import com.simonrowe.coparent.persistence.CoparentMongoOperations;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

/**
 * Creates CoParent's {@code concerns} collection and its index. {@code auto-index-creation} is
 * off, so the index exists only here, and {@code RestoreService} calls {@link #createIndexes}
 * directly because a restore drops the collection and Mongock never re-runs a recorded unit.
 */
@ChangeUnit(id = "create-coparent-concerns", order = "075", author = "simonrowe")
public class V075CreateCoparentConcerns {

  public static final String CONCERNS = Concern.COLLECTION;

  private static final Logger log = LoggerFactory.getLogger(V075CreateCoparentConcerns.class);

  @Execution
  public void execution(final CoparentMongoOperations operations) {
    createIndexes(operations.template());
    log.info("Ensured CoParent concerns collection and index");
  }

  /** Creates the collection when missing and its index. */
  public static void createIndexes(final MongoTemplate mongoTemplate) {
    if (!mongoTemplate.collectionExists(CONCERNS)) {
      mongoTemplate.createCollection(CONCERNS);
    }
    // Every read: one parent's own entries in one family.
    mongoTemplate.indexOps(CONCERNS).createIndex(new Index()
        .named("idx_coparent_concern_family_author")
        .on("familyId", Sort.Direction.ASC)
        .on("authorParentId", Sort.Direction.ASC)
        .on("deletedAt", Sort.Direction.ASC)
        .on("content.occurredOn", Sort.Direction.DESC));
  }

  @RollbackExecution
  public void rollback() {
    // Concerns are written by parents and exist nowhere else; dropping them would lose them.
  }
}
