package com.simonrowe.dashboard;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The latency panel: every timed route over the window, slowest first.
 *
 * @param recording whether requests are being timed on this server
 * @param since the first hour with any timing, or null when none is stored
 * @param timeZone the zone the days are cut in
 * @param days the days covered, oldest first
 * @param overall every request to a route that is not model-backed, merged
 * @param routes one row per route, by p95 descending
 * @param generatedAt when this report was built
 */
public record LatencyReport(
    boolean recording,
    Instant since,
    String timeZone,
    List<LocalDate> days,
    Overall overall,
    List<RouteLatency> routes,
    Instant generatedAt
) {

  /**
   * All ordinary (not model-backed) traffic together.
   *
   * @param requests requests in the window
   * @param errors of which 5xx
   * @param p95 milliseconds, or null with no requests
   */
  public record Overall(long requests, long errors, Long p95) {
  }

  /**
   * One route.
   *
   * @param method the HTTP method
   * @param uri the route template
   * @param modelBacked whether it waits on a language model, so is slow by design
   * @param requests requests in the window
   * @param errors of which 5xx
   * @param meanMillis the mean duration
   * @param p50 milliseconds
   * @param p95 milliseconds
   * @param p99 milliseconds
   * @param daily p95 per day, aligned with {@link LatencyReport#days()}
   * @param trend the last 24 hours against the rest of the window
   */
  public record RouteLatency(
      String method,
      String uri,
      boolean modelBacked,
      long requests,
      long errors,
      long meanMillis,
      Long p50,
      Long p95,
      Long p99,
      List<DayLatency> daily,
      Trend trend
  ) {
  }

  /**
   * One route on one day.
   *
   * @param date the day
   * @param requests requests that day
   * @param p95 milliseconds, or null with no requests
   */
  public record DayLatency(LocalDate date, long requests, Long p95) {
  }

  /**
   * How the last 24 hours compare with the rest of the window.
   *
   * @param direction which way p95 moved, or {@code UNKNOWN} with too few requests to say
   * @param changePercent the p95 change, or null when unknown
   */
  public record Trend(Direction direction, Integer changePercent) {
  }

  /** Which way a route's p95 moved. */
  public enum Direction {
    SLOWER, FASTER, STEADY, UNKNOWN
  }
}
