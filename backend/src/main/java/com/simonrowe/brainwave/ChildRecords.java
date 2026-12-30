package com.simonrowe.brainwave;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

/** Removes everything about a child, from the app and from a restored backup alike. */
public final class ChildRecords {

  /** Collections holding a row's child in {@code childId}. */
  static final List<String> BY_CHILD = Stream.concat(Stream.of(WordSet.COLLECTION,
      Attempt.COLLECTION, Sticker.COLLECTION, PointsEntry.COLLECTION, PlaySession.COLLECTION,
      ReadingAttempt.COLLECTION, Paper.COLLECTION), Course.byChild().stream()).toList();

  private ChildRecords() {
  }

  /** Records the removal first, so a crash part way is finished by doing it again. */
  static void remove(final MongoTemplate mongo, final String childId, final Instant now) {
    mongo.save(new Removal(childId, now));
    erase(mongo, childId);
  }

  /** Removes again every child on the removals list, after a restore brought them back. */
  public static void eraseRemoved(final MongoTemplate mongo) {
    mongo.findAll(Removal.class).forEach(removal -> erase(mongo, removal.childId()));
  }

  static void erase(final MongoTemplate mongo, final String childId) {
    BY_CHILD.forEach(collection -> mongo.remove(
        Query.query(Criteria.where("childId").is(childId)), collection));
    // All of these keep the child's id as their own.
    for (final Course course : Course.values()) {
      mongo.remove(WordLibrary.byId(childId), course.rounds());
    }
    mongo.remove(WordLibrary.byId(childId), ReadingRound.class);
    mongo.remove(WordLibrary.byId(childId), Round.class);
    mongo.remove(WordLibrary.byId(childId), Child.class);
  }
}
