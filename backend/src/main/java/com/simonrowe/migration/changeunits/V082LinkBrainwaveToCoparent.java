package com.simonrowe.migration.changeunits;

import com.simonrowe.brainwave.BrainwaveMongo;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.data.mongodb.core.query.Criteria;

/**
 * Lets a child in CoParent be linked to one child in the learning game and no more. A restore
 * calls {@link #createIndexes} too, for the reason given in {@link V076CreateBrainwave}.
 */
@ChangeUnit(id = "link-brainwave-to-coparent", order = "082", author = "simonrowe")
public class V082LinkBrainwaveToCoparent {

  private static final Logger LOG = LoggerFactory.getLogger(V082LinkBrainwaveToCoparent.class);

  @Execution
  public void execution(final BrainwaveMongo mongo) {
    createIndexes(mongo.template());
    LOG.info("Ensured the index linking Brainwave children to CoParent's");
  }

  /** Creates the index. Only linked children are in it, so any number can be unlinked. */
  public static void createIndexes(final MongoTemplate mongo) {
    mongo.indexOps("children").createIndex(new Index().named("idx_brainwave_child_coparent")
        .on("coparentChildId", Sort.Direction.ASC).unique()
        .partial(PartialIndexFilter.of(Criteria.where("coparentChildId").type(2))));
  }

  @RollbackExecution
  public void rollback() {
    // An index with nothing linked is harmless, and the links are the owner's.
  }
}
