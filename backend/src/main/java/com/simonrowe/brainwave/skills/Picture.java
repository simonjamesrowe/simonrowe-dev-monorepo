package com.simonrowe.brainwave.skills;

import java.util.List;

/**
 * Something to look at with a question. The browser draws it from the numbers.
 *
 * @param numbers what to draw, in an order each kind of picture has its own rule for
 * @param labels words or measurements to write on it
 * @param description the same picture in words, for a child who cannot see it
 */
public record Picture(Kind kind, List<Integer> numbers, List<String> labels,
    String description) {

  /**
   * What each one's numbers are.
   *
   * <ul>
   * <li>BAR: parts shaded, parts altogether
   * <li>CLOCK: hour, minute
   * <li>RECTANGLE, TRIANGLE, PARALLELOGRAM: width, height; labels are the measurements
   * <li>CUBOID: length, width, height; labels are the measurements
   * <li>ANGLE: degrees
   * <li>LINE_ANGLES, POINT_ANGLES, TRIANGLE_ANGLES, CROSSED_ANGLES: the angles in order; labels
   *     are what is written in each
   * <li>CHART: the gap between lines, then a value for each label
   * <li>PIE: the size of each slice, for each label
   * <li>GRID: across, up
   * </ul>
   */
  public enum Kind {
    BAR, CLOCK, RECTANGLE, TRIANGLE, PARALLELOGRAM, CUBOID, ANGLE, LINE_ANGLES, POINT_ANGLES,
    TRIANGLE_ANGLES, CROSSED_ANGLES, CHART, PIE, GRID
  }
}
