package com.simonrowe.brainwave;

import com.simonrowe.migration.changeunits.V076CreateBrainwave;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;

/** Puts Brainwave's database back to empty, with its indexes, between tests. */
public final class BrainwaveTestData {

  private BrainwaveTestData() {
  }

  /** Empties rather than drops: making eleven collections again takes seconds, every test. */
  public static void empty(final MongoTemplate mongo) {
    V076CreateBrainwave.createIndexes(mongo);
    V076CreateBrainwave.COLLECTIONS.forEach(
        name -> mongo.getCollection(name).deleteMany(new Document()));
  }
}
