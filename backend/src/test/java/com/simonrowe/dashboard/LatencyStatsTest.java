package com.simonrowe.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LatencyStatsTest {

  @Test
  void emptyHistogramHasNoPercentiles() {
    assertThat(new LatencyStats().percentile(0.95)).isNull();
  }

  @Test
  void requestLandsInTheFirstBoundItDoesNotExceed() {
    LatencyStats stats = new LatencyStats();
    stats.record(10, false);
    stats.record(10.2, false);
    stats.record(0, false);

    long[] counts = stats.counts();
    assertThat(counts[0]).isEqualTo(1);
    assertThat(counts[indexOf(10)]).isEqualTo(1);
    assertThat(counts[indexOf(15)]).isEqualTo(1);
  }

  @Test
  void percentilesInterpolateWithinTheirBucket() {
    LatencyStats stats = new LatencyStats();
    // 100 requests evenly in the (100, 150] bucket.
    for (int i = 0; i < 100; i++) {
      stats.record(120, false);
    }

    assertThat(stats.percentile(0.5)).isEqualTo(125);
    assertThat(stats.percentile(0.95)).isEqualTo(148);
  }

  @Test
  void slowTailMovesTheP99NotTheMedian() {
    LatencyStats stats = new LatencyStats();
    for (int i = 0; i < 98; i++) {
      stats.record(20, false);
    }
    stats.record(4_000, true);
    stats.record(4_000, false);

    assertThat(stats.percentile(0.5)).isLessThanOrEqualTo(20);
    assertThat(stats.percentile(0.99)).isGreaterThan(3_000);
    assertThat(stats.errors()).isEqualTo(1);
    assertThat(stats.count()).isEqualTo(100);
  }

  @Test
  void slowerThanTheTopBoundCountsAsOverflowAndReadsAsTheTopBound() {
    LatencyStats stats = new LatencyStats();
    stats.record(500_000, false);

    assertThat(stats.overflow()).isEqualTo(1);
    assertThat(stats.percentile(0.5)).isEqualTo(120_000);
  }

  @Test
  void mergeAddsEverything() {
    LatencyStats a = new LatencyStats();
    a.record(5, false);
    LatencyStats b = new LatencyStats();
    b.record(5, true);
    b.record(200_000, false);

    a.merge(b);

    assertThat(a.count()).isEqualTo(3);
    assertThat(a.errors()).isEqualTo(1);
    assertThat(a.overflow()).isEqualTo(1);
    assertThat(a.counts()[indexOf(5)]).isEqualTo(2);
  }

  @Test
  void storedBucketWithAnUnknownBoundGoesToTheNextBoundUpNeverDown() {
    LatencyStats stats = new LatencyStats();
    stats.addBucket(11, 4);
    stats.addBucket(999_999, 1);

    assertThat(stats.counts()[indexOf(15)]).isEqualTo(4);
    assertThat(stats.overflow()).isEqualTo(1);
  }

  private static int indexOf(final long bound) {
    for (int i = 0; i < LatencyStats.BOUNDS_MS.length; i++) {
      if (LatencyStats.BOUNDS_MS[i] == bound) {
        return i;
      }
    }
    throw new IllegalArgumentException("no bound " + bound);
  }
}
