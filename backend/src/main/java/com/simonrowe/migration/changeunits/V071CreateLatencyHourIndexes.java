package com.simonrowe.migration.changeunits;

import com.simonrowe.dashboard.LatencyHour;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.time.Duration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

/**
 * Creates the TTL index on {@code latency_hours}, the admin dashboard's request timings.
 *
 * <p>One index serves both the dashboard's window read on {@code hourStart} and expiry 30 days
 * after the hour began, the longest window the dashboard offers. Indexes only. Not in the
 * backup, so a restore never drops it.
 */
@ChangeUnit(id = "create-latency-hour-indexes", order = "071", author = "simonrowe")
public class V071CreateLatencyHourIndexes {

  static final String HOUR_START_INDEX = "idx_latency_hour_start_ttl";
  static final Duration RETENTION = Duration.ofDays(30);

  @Execution
  public void execution(final MongoTemplate mongoTemplate) {
    createIndexes(mongoTemplate);
  }

  @RollbackExecution
  public void rollback(final MongoTemplate mongoTemplate) {
    mongoTemplate.indexOps(LatencyHour.COLLECTION).dropIndex(HOUR_START_INDEX);
  }

  /**
   * Idempotent, so safe to call again.
   *
   * @param mongoTemplate the template to create indexes through
   */
  public static void createIndexes(final MongoTemplate mongoTemplate) {
    mongoTemplate.indexOps(LatencyHour.COLLECTION).createIndex(new Index()
        .named(HOUR_START_INDEX)
        .on("hourStart", Sort.Direction.ASC)
        .expire(RETENTION));
  }
}
