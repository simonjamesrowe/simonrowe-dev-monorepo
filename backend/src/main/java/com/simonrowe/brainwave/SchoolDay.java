package com.simonrowe.brainwave;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

/** Dates as the children see them: London's, with a week that starts on Monday. */
final class SchoolDay {

  static final ZoneId LONDON = ZoneId.of("Europe/London");

  private SchoolDay() {
  }

  static LocalDate today(final Clock clock) {
    return LocalDate.now(clock.withZone(LONDON));
  }

  static LocalDate weekOf(final LocalDate day) {
    return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
  }
}
