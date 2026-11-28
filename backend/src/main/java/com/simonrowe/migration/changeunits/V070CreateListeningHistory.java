package com.simonrowe.migration.changeunits;

import com.simonrowe.playlist.ListeningRecord;
import com.simonrowe.playlist.PlaylistItem;
import com.simonrowe.playlist.PlaylistItemStatus;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.util.Date;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

/**
 * Creates {@code listening_history} and fills it from what the playlist still remembers.
 *
 * <p>The playlist keeps a listened item for 30 days, so the backfill can only reach that far
 * back, and it reads {@code listenedAt}, which a second listen overwrites: a backfilled row's
 * first listen is the latest one the playlist saw, never earlier than the truth. Each row is
 * written with {@code $min}/{@code $max}, the same operators {@code PlaylistService} uses, so
 * re-running this, or a listen recorded before it ran, cannot move a first listen later.
 *
 * <p>Writes rows but deletes nothing, and never touches the playlist.
 */
@ChangeUnit(id = "create-listening-history", order = "070", author = "simonrowe")
public class V070CreateListeningHistory {

  static final String FIRST_LISTENED_INDEX = "idx_listening_first_listened";

  private static final Logger LOG = LoggerFactory.getLogger(V070CreateListeningHistory.class);

  @Execution
  public void execution(final MongoTemplate mongoTemplate) {
    createIndexes(mongoTemplate);
    int filled = backfill(mongoTemplate);
    LOG.info("Listening history backfilled from {} listened playlist item(s)", filled);
  }

  @RollbackExecution
  public void rollback(final MongoTemplate mongoTemplate) {
    mongoTemplate.indexOps(ListeningRecord.COLLECTION).dropIndex(FIRST_LISTENED_INDEX);
  }

  /**
   * Idempotent; also called after a restore, which drops the collection's indexes with it.
   *
   * @param mongoTemplate the template to create indexes through
   */
  public static void createIndexes(final MongoTemplate mongoTemplate) {
    if (!mongoTemplate.collectionExists(ListeningRecord.COLLECTION)) {
      mongoTemplate.createCollection(ListeningRecord.COLLECTION);
    }
    // Both dashboard reads use firstListenedAt alone: a window on it, and the earliest one
    // (listeningSince). Content type is split in the application, so it is not in the key: a
    // compound (contentType, firstListenedAt) index could serve neither without a filter on type.
    mongoTemplate.indexOps(ListeningRecord.COLLECTION).createIndex(new Index()
        .named(FIRST_LISTENED_INDEX)
        .on("firstListenedAt", Sort.Direction.ASC));
  }

  static int backfill(final MongoTemplate mongoTemplate) {
    Query listened = Query.query(Criteria.where("status").is(PlaylistItemStatus.LISTENED.name())
        .and("listenedAt").ne(null));
    int filled = 0;
    for (Document item : mongoTemplate.find(listened, Document.class, PlaylistItem.COLLECTION)) {
      Date at = item.getDate("listenedAt");
      String id = item.getString("_id");
      // Kept although the query asks for both: a hand-edited row must not stop the migration.
      if (at == null || id == null) {
        continue;
      }
      mongoTemplate.upsert(
          Query.query(Criteria.where("_id").is(id)),
          new Update()
              .setOnInsert("contentType", item.getString("contentType"))
              .setOnInsert("contentId", item.getString("contentId"))
              .setOnInsert("listens", 1)
              .min("firstListenedAt", at)
              .max("lastListenedAt", at),
          ListeningRecord.COLLECTION);
      filled++;
    }
    return filled;
  }
}
