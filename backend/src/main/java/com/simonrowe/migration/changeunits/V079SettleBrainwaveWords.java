package com.simonrowe.migration.changeunits;

import com.simonrowe.brainwave.BrainwaveMongo;
import com.simonrowe.brainwave.Word;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

/**
 * Lets go the words that were waiting for a grown-up to listen to them, now that nobody has to.
 * Their recordings are looked up again by the worker, which finds the file already made and works
 * out afresh where the word on its own starts, so nothing is paid for twice.
 */
@ChangeUnit(id = "settle-brainwave-words", order = "079", author = "simonrowe")
public class V079SettleBrainwaveWords {

  /** What the earlier version wrote. A child's report is not here: that still stands. */
  static final List<String> SETTLED = List.of("Can be said two ways. Listen to it.",
      "The recording did not come out as word, sentence, word.");

  private static final Logger LOG = LoggerFactory.getLogger(V079SettleBrainwaveWords.class);

  @Execution
  public void execution(final BrainwaveMongo mongo) {
    final long settled = mongo.template().updateMulti(
        Query.query(Criteria.where("problem").in(SETTLED)),
        new Update().set("problem", null).set("clip", null).set("failures", 0), Word.class)
        .getModifiedCount();
    LOG.info("Settled {} Brainwave words that were waiting to be listened to", settled);
  }

  @RollbackExecution
  public void rollback() {
    // Nothing to put back: the worker makes the recordings available again by itself.
  }
}
