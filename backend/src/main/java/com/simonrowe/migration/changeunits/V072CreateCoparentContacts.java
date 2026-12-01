package com.simonrowe.migration.changeunits;

import com.simonrowe.coparent.model.FamilyContact;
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
 * Creates CoParent's {@code contacts} collection and its index (spec 058).
 * {@code auto-index-creation} is off, so the index exists only here, and {@code RestoreService}
 * calls {@link #createIndexes} directly because a restore drops the collection and Mongock never
 * re-runs a recorded unit.
 */
@ChangeUnit(id = "create-coparent-contacts", order = "072", author = "simonrowe")
public class V072CreateCoparentContacts {

  public static final String CONTACTS = FamilyContact.COLLECTION;

  private static final Logger log = LoggerFactory.getLogger(V072CreateCoparentContacts.class);

  @Execution
  public void execution(final CoparentMongoOperations operations) {
    createIndexes(operations.template());
    log.info("Ensured CoParent contacts collection and index");
  }

  /** Creates the collection when missing and its index. */
  public static void createIndexes(final MongoTemplate mongoTemplate) {
    if (!mongoTemplate.collectionExists(CONTACTS)) {
      mongoTemplate.createCollection(CONTACTS);
    }
    // The Contacts page and Quick add's lookup: a family's archived or unarchived contacts.
    mongoTemplate.indexOps(CONTACTS).createIndex(new Index()
        .named("idx_coparent_contact_family_archived_kind")
        .on("familyId", Sort.Direction.ASC)
        .on("archivedAt", Sort.Direction.ASC)
        .on("kind", Sort.Direction.ASC));
  }

  @RollbackExecution
  public void rollback() {
    // Contacts are typed in by parents and exist nowhere else; dropping them would lose them.
  }
}
