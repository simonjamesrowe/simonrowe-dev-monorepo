package com.simonrowe.dashboard;

import java.time.Instant;
import java.util.List;

/**
 * What the articles listened to, and the articles summarised, were about.
 *
 * @param tagging whether the theme sweep runs on this server
 * @param days the window, in days back from now
 * @param listened articles last listened to in the window
 * @param summarised articles summarised in the window
 * @param generatedAt when this report was built
 */
public record ThemeReport(
    boolean tagging,
    int days,
    Breakdown listened,
    Breakdown summarised,
    Instant generatedAt
) {

  /**
   * One set of articles by theme. An article with two themes counts once under each, so the
   * counts add up to more than {@code total}: read each as "how many of the articles".
   *
   * @param total articles in the set
   * @param untagged of which have no theme yet
   * @param themes themes with at least one article, most first, {@code other} last
   */
  public record Breakdown(long total, long untagged, List<ThemeCount> themes) {
  }

  /**
   * One theme.
   *
   * @param key the theme key
   * @param label its display name
   * @param articles how many of the set's articles carry it
   * @param topSources the publishers that contributed most, at most three
   */
  public record ThemeCount(String key, String label, long articles, List<String> topSources) {
  }
}
