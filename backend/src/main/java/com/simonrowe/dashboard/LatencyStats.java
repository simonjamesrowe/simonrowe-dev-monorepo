package com.simonrowe.dashboard;

import java.util.Arrays;

/**
 * A latency histogram on fixed bounds, and the percentile arithmetic over it. Pure, so every
 * edge is tested without a server or a database.
 *
 * <p>Fixed, roughly logarithmic bounds from 1ms to 120s: about 25% wide at every scale, which
 * is as precise as a dashboard needs, and fixed so any two hours merge by adding counts. The top
 * bound is 120s because recipe reading is allowed 90s.
 */
public final class LatencyStats {

  /** Upper bounds, in milliseconds. A request lands in the first bound it does not exceed. */
  public static final long[] BOUNDS_MS = {
      1, 2, 3, 5, 7, 10, 15, 20, 30, 50, 75, 100, 150, 200, 300, 500, 750,
      1_000, 1_500, 2_000, 3_000, 5_000, 7_500, 10_000, 15_000, 20_000, 30_000, 45_000,
      60_000, 90_000, 120_000
  };

  private final long[] counts = new long[BOUNDS_MS.length];
  private long overflow;
  private long count;
  private long errors;
  private double totalMillis;

  /**
   * Adds one request.
   *
   * @param millis how long it took
   * @param error whether it answered with a 5xx
   */
  public void record(final double millis, final boolean error) {
    int index = Arrays.binarySearch(BOUNDS_MS, (long) Math.ceil(Math.max(0, millis)));
    int bucket = index >= 0 ? index : -index - 1;
    if (bucket >= BOUNDS_MS.length) {
      overflow++;
    } else {
      counts[bucket]++;
    }
    count++;
    totalMillis += millis;
    if (error) {
      errors++;
    }
  }

  /**
   * Adds a stored hour.
   *
   * @param bound the bucket's upper bound in ms
   * @param requests how many requests it held
   */
  void addBucket(final long bound, final long requests) {
    int index = Arrays.binarySearch(BOUNDS_MS, bound);
    // A bound this build does not know (the list was changed) goes to the next one up, so a
    // request is never counted faster than it was.
    int bucket = index >= 0 ? index : -index - 1;
    if (bucket >= BOUNDS_MS.length) {
      overflow += requests;
    } else {
      counts[bucket] += requests;
    }
  }

  void addTotals(final long requests, final long failed, final double millis, final long over) {
    count += requests;
    errors += failed;
    totalMillis += millis;
    overflow += over;
  }

  /**
   * Adds another histogram into this one.
   *
   * @param other the histogram to add
   */
  void merge(final LatencyStats other) {
    for (int i = 0; i < counts.length; i++) {
      counts[i] += other.counts[i];
    }
    overflow += other.overflow;
    count += other.count;
    errors += other.errors;
    totalMillis += other.totalMillis;
  }

  /**
   * The value below which {@code quantile} of requests fell, interpolated linearly inside the
   * bucket it lands in. A quantile that lands past the top bound reads as the top bound.
   *
   * @param quantile between 0 and 1
   * @return milliseconds, or null when there are no requests
   */
  public Long percentile(final double quantile) {
    long bucketed = bucketed();
    if (bucketed + overflow == 0) {
      return null;
    }
    double rank = quantile * (bucketed + overflow);
    long seen = 0;
    for (int i = 0; i < counts.length; i++) {
      if (counts[i] == 0) {
        continue;
      }
      if (seen + counts[i] >= rank) {
        long lower = i == 0 ? 0 : BOUNDS_MS[i - 1];
        double within = (rank - seen) / counts[i];
        return Math.round(lower + within * (BOUNDS_MS[i] - lower));
      }
      seen += counts[i];
    }
    return BOUNDS_MS[BOUNDS_MS.length - 1];
  }

  private long bucketed() {
    long sum = 0;
    for (long c : counts) {
      sum += c;
    }
    return sum;
  }

  long[] counts() {
    return counts.clone();
  }

  public long overflow() {
    return overflow;
  }

  public long count() {
    return count;
  }

  public long errors() {
    return errors;
  }

  public double totalMillis() {
    return totalMillis;
  }
}
