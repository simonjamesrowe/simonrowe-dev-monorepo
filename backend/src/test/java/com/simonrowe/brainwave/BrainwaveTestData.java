package com.simonrowe.brainwave;

import com.simonrowe.migration.changeunits.V076CreateBrainwave;
import com.simonrowe.migration.changeunits.V077CreateBrainwaveMaths;
import com.simonrowe.migration.changeunits.V078CreateBrainwaveReading;
import com.simonrowe.migration.changeunits.V080CreateBrainwaveGrammarAndPapers;
import com.simonrowe.migration.changeunits.V081CreateBrainwaveHelpers;
import com.simonrowe.migration.changeunits.V082LinkBrainwaveToCoparent;
import java.time.DayOfWeek;
import java.time.Instant;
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

  /** A Year 3 child, "Pip", linked to a child in CoParent and in a family owned by "alice". */
  public static String linkedChild(final MongoTemplate mongo, final String coparentChildId) {
    empty(mongo);
    mongo.insert(new Family("family", "auth0|alice", null, null, null, Instant.EPOCH));
    mongo.insert(new Child("pip", "family", "Pip", "fox", 3, "x", DayOfWeek.FRIDAY,
        Instant.EPOCH, null, null, coparentChildId));
    return "pip";
  }

  /** One word spelt right first time that day by {@link #linkedChild}. */
  public static void spelt(final MongoTemplate mongo, final java.time.LocalDate day) {
    mongo.insert(new Attempt("answer", "family", "pip", "round", 0, 1, Round.Kind.PRACTICE,
        "word", "orange", "orange", true, 0, day.toString(), Instant.EPOCH));
  }

  /** Empties rather than drops: making every collection again takes seconds, every test. */
  public static void empty(final MongoTemplate mongo) {
    V076CreateBrainwave.createIndexes(mongo);
    V077CreateBrainwaveMaths.createIndexes(mongo);
    V078CreateBrainwaveReading.createIndexes(mongo);
    V080CreateBrainwaveGrammarAndPapers.createIndexes(mongo);
    V081CreateBrainwaveHelpers.createIndexes(mongo);
    V082LinkBrainwaveToCoparent.createIndexes(mongo);
    collections().forEach(name -> mongo.getCollection(name).deleteMany(new Document()));
  }
}
