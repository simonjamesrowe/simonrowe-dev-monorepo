package com.simonrowe.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.AbstractIntegrationTest;
import com.simonrowe.migration.changeunits.V071CreateLatencyHourIndexes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

/** The recorder's {@code $inc} upserts, hour attribution and TTL index, on a real Mongo. */
class LatencyRecorderIntegrationTest extends AbstractIntegrationTest {

  private static final Instant HOUR = Instant.parse("2026-11-28T14:00:00Z");

  @Autowired
  private MongoTemplate mongoTemplate;

  private LatencyRecorder recorder;

  @BeforeEach
  void setUp() {
    mongoTemplate.getCollection(LatencyHour.COLLECTION).drop();
    V071CreateLatencyHourIndexes.createIndexes(mongoTemplate);
    recorder = new LatencyRecorder(mongoTemplate, Clock.fixed(HOUR, ZoneOffset.UTC));
  }

  @AfterEach
  void tearDown() {
    mongoTemplate.getCollection(LatencyHour.COLLECTION).drop();
  }

  private LatencyHour stored(final String method, final String uri, final Instant hourStart) {
    return mongoTemplate.findById(method + " " + uri + "|" + hourStart, LatencyHour.class);
  }

  @Test
  void slicesOfOneHourAddUpIntoOneDocumentPerRoute() {
    recorder.record("GET", "/api/news", 12, false);
    recorder.record("GET", "/api/news", 40, false);
    recorder.record("POST", "/api/news/{articleId}/summary", 9_000, true);
    assertThat(recorder.flush(HOUR.plus(Duration.ofMinutes(5)))).isEqualTo(2);

    recorder.record("GET", "/api/news", 13, false);
    recorder.flush(HOUR.plus(Duration.ofMinutes(10)));

    LatencyHour news = stored("GET", "/api/news", HOUR);
    assertThat(news.count()).isEqualTo(3);
    assertThat(news.errors()).isZero();
    assertThat(news.totalMillis()).isEqualTo(65.0);
    assertThat(news.buckets()).containsEntry("b15", 2L).containsEntry("b50", 1L);
    LatencyHour summary = stored("POST", "/api/news/{articleId}/summary", HOUR);
    assertThat(summary.errors()).isEqualTo(1);
    assertThat(mongoTemplate.count(new Query(), LatencyHour.class)).isEqualTo(2);
  }

  @Test
  void sliceEndingOnTheHourBelongsToTheHourBefore() {
    recorder.record("GET", "/api/news", 12, false);

    recorder.flush(HOUR.plusSeconds(1));

    assertThat(stored("GET", "/api/news", HOUR.minus(Duration.ofHours(1)))).isNotNull();
    assertThat(stored("GET", "/api/news", HOUR)).isNull();
  }

  @Test
  void flushWithNothingRecordedWritesNothing() {
    assertThat(recorder.flush(HOUR.plus(Duration.ofMinutes(5)))).isZero();
    assertThat(mongoTemplate.count(new Query(), LatencyHour.class)).isZero();
  }

  @Test
  void storedHoursReadBackIntoTheSameReport() {
    for (int i = 0; i < 30; i++) {
      recorder.record("GET", "/api/blogs", 20, false);
    }
    recorder.flush(HOUR.plus(Duration.ofMinutes(5)));

    LatencyStats stats = LatencyService.toStats(stored("GET", "/api/blogs", HOUR));

    assertThat(stats.count()).isEqualTo(30);
    assertThat(stats.percentile(0.95)).isBetween(15L, 20L);
  }

  @Test
  void theChangeUnitExpiresHoursAfterThirtyDays() {
    Document index = mongoTemplate.getCollection(LatencyHour.COLLECTION).listIndexes()
        .into(new ArrayList<>()).stream()
        .filter(i -> "idx_latency_hour_start_ttl".equals(i.getString("name")))
        .findFirst()
        .orElseThrow();

    assertThat(((Number) index.get("expireAfterSeconds")).longValue())
        .isEqualTo(Duration.ofDays(30).toSeconds());
  }
}
