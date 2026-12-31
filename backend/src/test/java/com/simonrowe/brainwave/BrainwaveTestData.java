package com.simonrowe.brainwave;

import com.simonrowe.migration.changeunits.V076CreateBrainwave;
import com.simonrowe.migration.changeunits.V077CreateBrainwaveMaths;
import com.simonrowe.migration.changeunits.V078CreateBrainwaveReading;
import com.simonrowe.migration.changeunits.V080CreateBrainwaveGrammarAndPapers;
import com.simonrowe.migration.changeunits.V081CreateBrainwaveHelpers;
import java.util.List;
import java.util.stream.Stream;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;

/** Puts Brainwave's database back to empty, with its indexes, between tests. */
public final class BrainwaveTestData {

  private BrainwaveTestData() {
  }

  /** Every collection, wherever it was created. */
  static Stream<String> collections() {
    return Stream.of(V076CreateBrainwave.COLLECTIONS, V077CreateBrainwaveMaths.COLLECTIONS,
        V078CreateBrainwaveReading.COLLECTIONS, V080CreateBrainwaveGrammarAndPapers.COLLECTIONS,
        V081CreateBrainwaveHelpers.COLLECTIONS)
        .flatMap(List::stream);
  }

  /** Empties rather than drops: making every collection again takes seconds, every test. */
  public static void empty(final MongoTemplate mongo) {
    V076CreateBrainwave.createIndexes(mongo);
    V077CreateBrainwaveMaths.createIndexes(mongo);
    V078CreateBrainwaveReading.createIndexes(mongo);
    V080CreateBrainwaveGrammarAndPapers.createIndexes(mongo);
    V081CreateBrainwaveHelpers.createIndexes(mongo);
    collections().forEach(name -> mongo.getCollection(name).deleteMany(new Document()));
  }
}
