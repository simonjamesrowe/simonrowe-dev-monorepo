package com.simonrowe.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.dashboard.LatencyReport.Direction;
import com.simonrowe.dashboard.LatencyReport.RouteLatency;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LatencyServiceTest {

  private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");
  private static final List<LocalDate> DAYS = List.of(
      LocalDate.of(2026, 11, 26), LocalDate.of(2026, 11, 27), LocalDate.of(2026, 11, 28));
  private static final LatencyProperties PROPERTIES =
      new LatencyProperties(true, List.of("POST /api/news/{articleId}/summary"));

  /** An hour with {@code count} requests all in one bucket. */
  private static LatencyHour hour(final String method, final String uri, final Instant start,
      final long count, final long bound, final long errors) {
    return new LatencyHour(method + " " + uri + "|" + start, method, uri, start, count, errors,
        (double) count * bound, Map.of(LatencyHour.BUCKET_PREFIX + bound, count), 0);
  }

  @Test
  void slowestRouteFirstAndModelBackedOnesFlaggedButKeptOutOfTheOverall() {
    Instant start = NOW.minus(2, ChronoUnit.HOURS);
    List<LatencyHour> hours = List.of(
        hour("GET", "/api/news", start, 100, 50, 1),
        hour("GET", "/api/search", start, 50, 500, 0),
        hour("POST", "/api/news/{articleId}/summary", start, 10, 30_000, 0));

    LatencyReport report = LatencyService.build(hours, PROPERTIES, DAYS, NOW, start);

    assertThat(report.routes()).extracting(RouteLatency::uri).containsExactly(
        "/api/news/{articleId}/summary", "/api/search", "/api/news");
    assertThat(report.routes().get(0).modelBacked()).isTrue();
    assertThat(report.routes().get(1).modelBacked()).isFalse();
    assertThat(report.overall().requests()).isEqualTo(150);
    assertThat(report.overall().errors()).isEqualTo(1);
    assertThat(report.overall().p95()).isLessThan(30_000);
    assertThat(report.routes().get(2).meanMillis()).isEqualTo(50);
    assertThat(report.since()).isEqualTo(start);
  }

  @Test
  void hoursOfOneRouteMergeAndSplitIntoLondonDays() {
    List<LatencyHour> hours = List.of(
        hour("GET", "/api/news", Instant.parse("2026-11-26T10:00:00Z"), 10, 20, 0),
        hour("GET", "/api/news", Instant.parse("2026-11-28T09:00:00Z"), 30, 300, 0));

    RouteLatency route = LatencyService.build(hours, PROPERTIES, DAYS, NOW, null).routes().get(0);

    assertThat(route.requests()).isEqualTo(40);
    assertThat(route.daily()).extracting(LatencyReport.DayLatency::requests)
        .containsExactly(10L, 0L, 30L);
    assertThat(route.daily().get(1).p95()).isNull();
    assertThat(route.daily().get(2).p95()).isGreaterThan(route.daily().get(0).p95());
  }

  @Test
  void trendComparesTheLastDayWithTheRestAndNeedsEnoughRequests() {
    LatencyStats before = stats(40, 100);
    assertThat(LatencyService.trend(stats(40, 300), before).direction())
        .isEqualTo(Direction.SLOWER);
    assertThat(LatencyService.trend(stats(40, 30), before).direction())
        .isEqualTo(Direction.FASTER);
    assertThat(LatencyService.trend(stats(40, 100), before).direction())
        .isEqualTo(Direction.STEADY);
    assertThat(LatencyService.trend(stats(5, 300), before).direction())
        .isEqualTo(Direction.UNKNOWN);
  }

  @Test
  void bigPercentOfTinyNumberIsSteady() {
    // 5ms to 10ms is +100%, and nobody should be told about it.
    assertThat(LatencyService.trend(stats(40, 10), stats(40, 5)).direction())
        .isEqualTo(Direction.STEADY);
  }

  @Test
  void storedHoursWithOddBucketKeysAreReadSafely() {
    LatencyHour odd = new LatencyHour("x", "GET", "/api/x", NOW, 3, 0, 30,
        Map.of("b10", 2L, "nonsense", 9L, "bx", 1L), 1);

    LatencyStats stats = LatencyService.toStats(odd);

    assertThat(stats.count()).isEqualTo(3);
    assertThat(stats.overflow()).isEqualTo(1);
    assertThat(stats.percentile(0.5)).isNotNull();
  }

  @Test
  void nothingStoredIsAnEmptyReport() {
    LatencyReport report = LatencyService.build(new ArrayList<>(), PROPERTIES, DAYS, NOW, null);

    assertThat(report.routes()).isEmpty();
    assertThat(report.overall().p95()).isNull();
    assertThat(report.recording()).isTrue();
  }

  private static LatencyStats stats(final int count, final double millis) {
    LatencyStats stats = new LatencyStats();
    for (int i = 0; i < count; i++) {
      stats.record(millis, false);
    }
    return stats;
  }
}
