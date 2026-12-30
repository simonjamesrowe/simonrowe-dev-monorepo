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
 * Creates the collections and indexes for grammar and for practice papers in the children's game.
 * A restore calls {@link #createIndexes} too, for the reason given in {@link V076CreateBrainwave}.
 */
@ChangeUnit(id = "create-brainwave-grammar-and-papers", order = "080", author = "simonrowe")
public class V080CreateBrainwaveGrammarAndPapers {

  public static final List<String> COLLECTIONS =
      List.of("grammar_rounds", "grammar_attempts", "grammar_skills", "papers");
  private static final Logger LOG =
      LoggerFactory.getLogger(V080CreateBrainwaveGrammarAndPapers.class);

  @Execution
  public void execution(final BrainwaveMongo mongo) {
    createIndexes(mongo.template());
    LOG.info("Ensured Brainwave grammar and paper collections and indexes");
  }

  /** Creates the collections when missing and their indexes. */
  public static void createIndexes(final MongoTemplate mongo) {
    for (final String collection : COLLECTIONS) {
      if (!mongo.collectionExists(collection)) {
        mongo.createCollection(collection);
      }
    }
    mongo.indexOps("grammar_attempts").createIndex(new Index()
        .named("idx_brainwave_grammar_attempt_child_day")
        .on("childId", Sort.Direction.ASC).on("day", Sort.Direction.ASC));
    mongo.indexOps("grammar_attempts").createIndex(new Index()
        .named("idx_brainwave_grammar_attempt_child_round")
        .on("childId", Sort.Direction.ASC).on("roundId", Sort.Direction.ASC));
    mongo.indexOps("grammar_skills").createIndex(new Index()
        .named("idx_brainwave_grammar_skill_child").on("childId", Sort.Direction.ASC));
    mongo.indexOps("papers").createIndex(new Index().named("idx_brainwave_paper_child_finished")
        .on("childId", Sort.Direction.ASC).on("finishedAt", Sort.Direction.DESC));
  }

  @RollbackExecution
  public void rollback() {
    // A child's progress exists nowhere else; dropping it would lose their work.
  }
}
