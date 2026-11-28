package com.simonrowe.dashboard;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Articles arrived, summarised and listened to, per week.
 *
 * @param timeZone the zone the weeks are cut in
 * @param weeks one row per week, oldest first
 * @param listeningSince the earliest recorded listen, or null when none is recorded. Weeks
 *     before it have no listening history at all, so their {@code listened} is unknown, not 0
 * @param generatedAt when this report was built
 */
public record ContentFlowReport(
    String timeZone,
    List<Week> weeks,
    Instant listeningSince,
    Instant generatedAt
) {

  /**
   * One week, Monday to Sunday.
   *
   * @param weekStart the Monday
   * @param arrived articles aggregated that week, hidden ones included
   * @param summarised articles whose first summary was finished that week
   * @param listened articles first played to the end that week
   * @param postsListened blog posts first played to the end that week; kept apart because a
   *     post is not one of the articles the other three columns count
   */
  public record Week(
      LocalDate weekStart,
      long arrived,
      long summarised,
      long listened,
      long postsListened
  ) {
  }
}
