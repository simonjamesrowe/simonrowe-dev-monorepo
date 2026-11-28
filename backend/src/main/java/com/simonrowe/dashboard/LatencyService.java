package com.simonrowe.dashboard;

import com.simonrowe.dashboard.LatencyReport.DayLatency;
import com.simonrowe.dashboard.LatencyReport.Direction;
import com.simonrowe.dashboard.LatencyReport.Overall;
import com.simonrowe.dashboard.LatencyReport.RouteLatency;
import com.simonrowe.dashboard.LatencyReport.Trend;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/** Builds the latency panel from {@link LatencyHour}. */
@Service
public class LatencyService {

  static final ZoneId ZONE = ZoneId.of("Europe/London");

  /** Below this many requests on either side, a p95 change is noise, not a trend. */
  static final long TREND_MIN_REQUESTS = 20;
  /** A move smaller than this is steady however large it is in percent: 4ms to 6ms is +50%. */
  static final long TREND_MIN_MILLIS = 50;
  static final double TREND_RATIO = 1.3;

  private final LatencyProperties properties;
  private final MongoTemplate mongoTemplate;
  private final Clock clock;

  /**
   * Creates the service.
   *
   * @param properties latency settings
   * @param mongoTemplate where the hours live
   * @param clock the time source
   */
  public LatencyService(
      final LatencyProperties properties,
      final MongoTemplate mongoTemplate,
      final Clock clock) {
    this.properties = properties;
    this.mongoTemplate = mongoTemplate;
    this.clock = clock;
  }

  /**
   * The last {@code dayCount} days, today included.
   *
   * @param dayCount how many days, already clamped by the caller
   * @return the report
   */
  public LatencyReport report(final int dayCount) {
    Instant now = clock.instant();
    LocalDate today = now.atZone(ZONE).toLocalDate();
    List<LocalDate> days = new ArrayList<>();
    for (int i = dayCount - 1; i >= 0; i--) {
      days.add(today.minusDays(i));
    }
    Instant windowStart = days.getFirst().atStartOfDay(ZONE).toInstant();
    List<LatencyHour> hours = mongoTemplate.find(
        Query.query(Criteria.where("hourStart").gte(windowStart)), LatencyHour.class);
    LatencyHour first = mongoTemplate.findOne(
        new Query().with(Sort.by(Sort.Direction.ASC, "hourStart")).limit(1), LatencyHour.class);
    return build(hours, properties, days, now, first == null ? null : first.hourStart());
  }

  static LatencyReport build(
      final List<LatencyHour> hours,
      final LatencyProperties properties,
      final List<LocalDate> days,
      final Instant now,
      final Instant since) {
    Instant recentStart = now.minus(Duration.ofHours(24));
    Map<String, RouteAccumulator> routes = new LinkedHashMap<>();
    LatencyStats overall = new LatencyStats();
    for (LatencyHour hour : hours) {
      LatencyStats stats = toStats(hour);
      RouteAccumulator route = routes.computeIfAbsent(hour.method() + " " + hour.uri(),
          key -> new RouteAccumulator(hour.method(), hour.uri(),
              properties.isModelBacked(hour.method(), hour.uri())));
      route.total.merge(stats);
      route.byDay.computeIfAbsent(hour.hourStart().atZone(ZONE).toLocalDate(),
          d -> new LatencyStats()).merge(stats);
      (hour.hourStart().isBefore(recentStart) ? route.earlier : route.recent).merge(stats);
      if (!route.modelBacked) {
        overall.merge(stats);
      }
    }

    List<RouteLatency> rows = new ArrayList<>();
    for (RouteAccumulator route : routes.values()) {
      List<DayLatency> daily = new ArrayList<>();
      for (LocalDate day : days) {
        LatencyStats dayStats = route.byDay.get(day);
        daily.add(dayStats == null
            ? new DayLatency(day, 0, null)
            : new DayLatency(day, dayStats.count(), dayStats.percentile(0.95)));
      }
      LatencyStats total = route.total;
      long mean = total.count() == 0 ? 0 : Math.round(total.totalMillis() / total.count());
      rows.add(new RouteLatency(route.method, route.uri, route.modelBacked, total.count(),
          total.errors(), mean, total.percentile(0.5), total.percentile(0.95),
          total.percentile(0.99), List.copyOf(daily), trend(route.recent, route.earlier)));
    }
    rows.sort(Comparator.comparing(RouteLatency::p95,
        Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(RouteLatency::uri));

    return new LatencyReport(properties.enabled(), since, ZONE.getId(), List.copyOf(days),
        new Overall(overall.count(), overall.errors(), overall.percentile(0.95)),
        List.copyOf(rows), now);
  }

  static Trend trend(final LatencyStats recent, final LatencyStats earlier) {
    if (recent.count() < TREND_MIN_REQUESTS || earlier.count() < TREND_MIN_REQUESTS) {
      return new Trend(Direction.UNKNOWN, null);
    }
    long now = recent.percentile(0.95);
    long before = earlier.percentile(0.95);
    if (before == 0) {
      return new Trend(Direction.UNKNOWN, null);
    }
    double ratio = (double) now / before;
    int change = (int) Math.round((ratio - 1) * 100);
    if (Math.abs(now - before) < TREND_MIN_MILLIS) {
      return new Trend(Direction.STEADY, change);
    }
    if (ratio >= TREND_RATIO) {
      return new Trend(Direction.SLOWER, change);
    }
    if (ratio <= 1 / TREND_RATIO) {
      return new Trend(Direction.FASTER, change);
    }
    return new Trend(Direction.STEADY, change);
  }

  static LatencyStats toStats(final LatencyHour hour) {
    LatencyStats stats = new LatencyStats();
    stats.addTotals(hour.count(), hour.errors(), hour.totalMillis(), hour.overflow());
    // Kept although a written hour always has a map: one with no bucketed requests stores none.
    if (hour.buckets() != null) {
      for (Map.Entry<String, Long> bucket : hour.buckets().entrySet()) {
        Long bound = parseBound(bucket.getKey());
        if (bound != null && bucket.getValue() != null) {
          stats.addBucket(bound, bucket.getValue());
        }
      }
    }
    return stats;
  }

  private static Long parseBound(final String key) {
    if (key == null || !key.startsWith(LatencyHour.BUCKET_PREFIX)) {
      return null;
    }
    try {
      return Long.parseLong(key.substring(LatencyHour.BUCKET_PREFIX.length()));
    } catch (NumberFormatException e) {
      return null;
    }
  }

  /** One route's histograms while the report is built. */
  private static final class RouteAccumulator {
    private final String method;
    private final String uri;
    private final boolean modelBacked;
    private final LatencyStats total = new LatencyStats();
    private final LatencyStats recent = new LatencyStats();
    private final LatencyStats earlier = new LatencyStats();
    private final Map<LocalDate, LatencyStats> byDay = new HashMap<>();

    RouteAccumulator(final String method, final String uri, final boolean modelBacked) {
      this.method = method;
      this.uri = uri;
      this.modelBacked = modelBacked;
    }
  }
}
