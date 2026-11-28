package com.simonrowe.migration.changeunits;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.playlist.ListeningRecord;
import com.simonrowe.playlist.PlaylistContentType;
import com.simonrowe.playlist.PlaylistItem;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

/** Runs V070 for real against Mongo, including its interaction with a live listen. */
class V070CreateListeningHistoryTest extends AbstractIntegrationTest {

  private static final Instant HEARD = Instant.parse("2026-11-20T08:00:00Z");

  @Autowired
  private MongoTemplate mongoTemplate;

  @BeforeEach
  @AfterEach
  void clean() {
    mongoTemplate.remove(new Query(), PlaylistItem.class);
    mongoTemplate.getCollection(ListeningRecord.COLLECTION).drop();
  }

  private void playlistItem(final String id, final String status, final Instant listenedAt) {
    Document item = new Document("_id", id)
        .append("contentType", id.substring(0, id.indexOf(':')))
        .append("contentId", id.substring(id.indexOf(':') + 1))
        .append("status", status);
    if (listenedAt != null) {
      item.append("listenedAt", Date.from(listenedAt));
    }
    mongoTemplate.insert(item, PlaylistItem.COLLECTION);
  }

  @Test
  void copiesListenedItemsOnlyAndCreatesTheIndex() {
    playlistItem("ARTICLE_SUMMARY:a-1", "LISTENED", HEARD);
    playlistItem("BLOG:b-1", "LISTENED", HEARD.plusSeconds(60));
    playlistItem("ARTICLE_SUMMARY:a-2", "QUEUED", null);

    new V070CreateListeningHistory().execution(mongoTemplate);

    ListeningRecord article = mongoTemplate.findById("ARTICLE_SUMMARY:a-1", ListeningRecord.class);
    assertThat(article.contentType()).isEqualTo(PlaylistContentType.ARTICLE_SUMMARY);
    assertThat(article.contentId()).isEqualTo("a-1");
    assertThat(article.firstListenedAt()).isEqualTo(HEARD);
    assertThat(article.listens()).isEqualTo(1);
    assertThat(mongoTemplate.findById("BLOG:b-1", ListeningRecord.class)).isNotNull();
    assertThat(mongoTemplate.findById("ARTICLE_SUMMARY:a-2", ListeningRecord.class)).isNull();
    assertThat(mongoTemplate.getCollection(ListeningRecord.COLLECTION).listIndexes()
        .into(new ArrayList<>()))
        .anySatisfy(index -> {
          assertThat(index.getString("name"))
              .isEqualTo(V070CreateListeningHistory.FIRST_LISTENED_INDEX);
          // Single-field, so the window read and the earliest-listen sort can both use it.
          assertThat(index.get("key", Document.class).keySet())
              .containsExactly("firstListenedAt");
        });
  }

  @Test
  void neverMovesAnEarlierFirstListenLaterAndIsSafeToRunTwice() {
    // A listen already recorded before the backfill, earlier than the playlist's (overwritten)
    // listenedAt: the backfill must keep the earlier one.
    Instant earlier = HEARD.minusSeconds(86_400);
    mongoTemplate.insert(new Document("_id", "ARTICLE_SUMMARY:a-1")
        .append("contentType", "ARTICLE_SUMMARY").append("contentId", "a-1")
        .append("firstListenedAt", Date.from(earlier))
        .append("lastListenedAt", Date.from(earlier))
        .append("listens", 2), ListeningRecord.COLLECTION);
    playlistItem("ARTICLE_SUMMARY:a-1", "LISTENED", HEARD);

    new V070CreateListeningHistory().execution(mongoTemplate);
    new V070CreateListeningHistory().execution(mongoTemplate);

    ListeningRecord record = mongoTemplate.findById("ARTICLE_SUMMARY:a-1", ListeningRecord.class);
    assertThat(record.firstListenedAt()).isEqualTo(earlier);
    assertThat(record.lastListenedAt()).isEqualTo(HEARD);
    assertThat(record.listens()).isEqualTo(2);
    assertThat(mongoTemplate.count(new Query(), ListeningRecord.class)).isEqualTo(1);
  }
}
