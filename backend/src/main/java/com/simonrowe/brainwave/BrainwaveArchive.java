package com.simonrowe.brainwave;

import com.simonrowe.migration.changeunits.V076CreateBrainwave;
import com.simonrowe.migration.changeunits.V077CreateBrainwaveMaths;
import com.simonrowe.migration.changeunits.V078CreateBrainwaveReading;
import com.simonrowe.migration.changeunits.V080CreateBrainwaveGrammarAndPapers;
import com.simonrowe.migration.changeunits.V081CreateBrainwaveHelpers;
import com.simonrowe.migration.changeunits.V082LinkBrainwaveToCoparent;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;

/**
 * What the nightly backup takes from Brainwave and how a restore puts it back. An album is weeks
 * of a child's work and exists nowhere else.
 *
 * @param mongo Brainwave's own database
 * @param mediaPath the voice recordings, which cost voice allowance to make again
 */
public record BrainwaveArchive(MongoTemplate mongo, String mediaPath) {

  /** Where the recordings go in the archive. */
  public static final String MEDIA_PREFIX = "brainwave-media/";

  /** Every collection except the signed-in laptops: after a restore they are set up again. */
  public static final List<String> COLLECTIONS = Stream.of(V076CreateBrainwave.COLLECTIONS,
          V077CreateBrainwaveMaths.COLLECTIONS, V078CreateBrainwaveReading.COLLECTIONS,
          V080CreateBrainwaveGrammarAndPapers.COLLECTIONS, V081CreateBrainwaveHelpers.COLLECTIONS)
      .flatMap(List::stream)
      .filter(name -> !name.equals(PlaySession.COLLECTION)).toList();

  /** Where a collection goes in the archive. */
  public static String entry(final String collection) {
    return "databases/brainwave/collections/" + collection + ".json";
  }

  public String databaseName() {
    return mongo.getDb().getName();
  }

  /**
   * Replaces the data with a backup's. A backup made before Brainwave existed has none, and
   * leaves what is here alone.
   *
   * <p>A child or a helper removed since the backup was made would come back with it, so the list
   * of who was removed is added to the backup's own, never replaced by it, and they go again.
   */
  public void restore(final Map<String, List<Document>> backedUp) {
    if (backedUp.isEmpty()) {
      return;
    }
    final List<Removal> removedHere = mongo.findAll(Removal.class);
    backedUp.forEach((collection, documents) -> {
      mongo.dropCollection(collection);
      if (!documents.isEmpty()) {
        mongo.insert(documents, collection);
      }
    });
    removedHere.forEach(mongo::save);
    ChildRecords.eraseRemoved(mongo);
    // Without the unique ones, opening the app twice could make a second, empty family.
    V076CreateBrainwave.createIndexes(mongo);
    V077CreateBrainwaveMaths.createIndexes(mongo);
    V078CreateBrainwaveReading.createIndexes(mongo);
    V080CreateBrainwaveGrammarAndPapers.createIndexes(mongo);
    V081CreateBrainwaveHelpers.createIndexes(mongo);
    V082LinkBrainwaveToCoparent.createIndexes(mongo);
  }
}
