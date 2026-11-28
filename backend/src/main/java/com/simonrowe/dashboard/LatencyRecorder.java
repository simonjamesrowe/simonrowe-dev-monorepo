package com.simonrowe.dashboard;

import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Collects request timings in memory and adds them to {@link LatencyHour} every five minutes.
 *
 * <p>Why not Micrometer's {@code http.server.requests}: it already times every request, but
 * nothing scrapes it, its counters reset on every deploy, and reading per-hour percentiles out
 * of it means differencing cumulative histograms whose windowing depends on which registry is
 * behind it. Timing the request here and bucketing it on fixed bounds is a few lines with no
 * such assumption, and adds no buckets to {@code /actuator/prometheus}.
 *
 * <p>A record takes the read lock and a flush the write lock, so the flush swaps in an empty
 * map with no request half-way through being counted into the old one.
 */
public class LatencyRecorder {

  private static final Logger LOG = LoggerFactory.getLogger(LatencyRecorder.class);

  private final MongoTemplate mongoTemplate;
  private final Clock clock;
  private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
  private ConcurrentHashMap<RouteKey, LatencyStats> current = new ConcurrentHashMap<>();

  /**
   * Creates the recorder.
   *
   * @param mongoTemplate where hours are written
   * @param clock the time source
   */
  public LatencyRecorder(final MongoTemplate mongoTemplate, final Clock clock) {
    this.mongoTemplate = mongoTemplate;
    this.clock = clock;
  }

  /**
   * Counts one finished request.
   *
   * @param method the HTTP method
   * @param uri the route template
   * @param millis how long it took
   * @param error whether it answered with a 5xx or threw
   */
  public void record(final String method, final String uri, final double millis,
      final boolean error) {
    lock.readLock().lock();
    try {
      LatencyStats stats =
          current.computeIfAbsent(new RouteKey(method, uri), key -> new LatencyStats());
      synchronized (stats) {
        stats.record(millis, error);
      }
    } finally {
      lock.readLock().unlock();
    }
  }

  /** Writes the last five minutes. A slice that ends on the hour belongs to the hour before. */
  @Scheduled(cron = "0 */5 * * * *", zone = "UTC")
  public void scheduledFlush() {
    flush(clock.instant());
  }

  /** Writes whatever has not been written yet, so a deploy loses nothing. */
  @PreDestroy
  public void flushOnShutdown() {
    flush(clock.instant());
  }

  /**
   * Adds everything counted since the last flush to the hour {@code at} falls in, minus 30s.
   *
   * @param at when the flush happens
   * @return how many routes were written
   */
  public int flush(final Instant at) {
    Map<RouteKey, LatencyStats> drained;
    lock.writeLock().lock();
    try {
      drained = current;
      current = new ConcurrentHashMap<>();
    } finally {
      lock.writeLock().unlock();
    }
    Instant hourStart = at.minusSeconds(30).truncatedTo(ChronoUnit.HOURS);
    int written = 0;
    for (Map.Entry<RouteKey, LatencyStats> entry : drained.entrySet()) {
      try {
        write(entry.getKey(), entry.getValue(), hourStart);
        written++;
      } catch (DataAccessException e) {
        // Put it back so the next flush tries again: a Mongo blip should cost a delay, not the
        // data. It then lands in whichever hour that flush falls in.
        LOG.warn("Could not store latency for {} {}: {}", entry.getKey().method(),
            entry.getKey().uri(), e.getMessage());
        putBack(entry.getKey(), entry.getValue());
      }
    }
    return written;
  }

  private void write(final RouteKey key, final LatencyStats stats, final Instant hourStart) {
    Update update = new Update()
        .setOnInsert("method", key.method())
        .setOnInsert("uri", key.uri())
        .setOnInsert("hourStart", hourStart)
        .inc("count", stats.count())
        .inc("errors", stats.errors())
        .inc("totalMillis", stats.totalMillis())
        .inc("overflow", stats.overflow());
    long[] counts = stats.counts();
    for (int i = 0; i < counts.length; i++) {
      if (counts[i] > 0) {
        update.inc("buckets." + LatencyHour.BUCKET_PREFIX + LatencyStats.BOUNDS_MS[i], counts[i]);
      }
    }
    String id = key.method() + " " + key.uri() + "|" + hourStart;
    mongoTemplate.upsert(Query.query(Criteria.where("_id").is(id)), update, LatencyHour.class);
  }

  private void putBack(final RouteKey key, final LatencyStats stats) {
    lock.readLock().lock();
    try {
      LatencyStats into = current.computeIfAbsent(key, k -> new LatencyStats());
      synchronized (into) {
        into.merge(stats);
      }
    } finally {
      lock.readLock().unlock();
    }
  }

  /**
   * A route: method and template.
   *
   * @param method the HTTP method
   * @param uri the route template
   */
  record RouteKey(String method, String uri) {
  }
}
