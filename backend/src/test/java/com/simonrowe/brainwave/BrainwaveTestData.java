package com.simonrowe.brainwave;

import com.simonrowe.migration.changeunits.V076CreateBrainwave;
import com.simonrowe.migration.changeunits.V077CreateBrainwaveMaths;
import java.util.stream.Stream;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;

/** Puts Brainwave's database back to empty, with its indexes, between tests. */
public final class BrainwaveTestData {

  private BrainwaveTestData() {
  }

  /** Empties rather than drops: making every collection again takes seconds, every test. */
  public static void empty(final MongoTemplate mongo) {
    V076CreateBrainwave.createIndexes(mongo);
    V077CreateBrainwaveMaths.createIndexes(mongo);
    Stream.concat(V076CreateBrainwave.COLLECTIONS.stream(),
        V077CreateBrainwaveMaths.COLLECTIONS.stream()).forEach(
            name -> mongo.getCollection(name).deleteMany(new Document()));
  }
}
