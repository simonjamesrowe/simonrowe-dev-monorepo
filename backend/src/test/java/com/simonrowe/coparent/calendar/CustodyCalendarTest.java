package com.simonrowe.coparent.calendar;

import static org.assertj.core.api.Assertions.assertThat;

import com.simonrowe.coparent.model.CalendarEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The arrangement CoParent was asked to hold for December 2026, which the browser's
 * {@code custody.test.ts} checks day for day too: from Monday 30 November, Simon 2 days, Rhian 2,
 * Simon 5, Rhian 5; Rhian from Friday 18 December to Christmas Day; Simon from Christmas Day to
 * Tuesday 5 January; then the rota again, in step.
 */
class CustodyCalendarTest {

  private static final ObjectId FAMILY = new ObjectId();
  private static final ObjectId CHILD = new ObjectId();
  private static final ObjectId SIMON = new ObjectId();
  private static final ObjectId RHIAN = new ObjectId();

  private static final CalendarEvent ROTA = rota("2026-11-30", null,
      block(SIMON, 2), block(RHIAN, 2), block(SIMON, 5), block(RHIAN, 5));
  private static final CalendarEvent RHIAN_HOLIDAY = block("2026-12-18", "2026-12-25", RHIAN);
  private static final CalendarEvent SIMON_HOLIDAY = block("2026-12-25", "2027-01-05", SIMON);
  private static final List<CalendarEvent> DECEMBER = List.of(ROTA, RHIAN_HOLIDAY, SIMON_HOLIDAY);

  @ParameterizedTest(name = "{0} is {1}''s")
  @CsvSource({
      "2026-11-30, simon", "2026-12-01, simon",
      "2026-12-02, rhian", "2026-12-03, rhian",
      "2026-12-04, simon", "2026-12-08, simon",
      "2026-12-09, rhian", "2026-12-13, rhian",
      "2026-12-14, simon", "2026-12-17, rhian",
      // The holiday overrides the rota, which gives Simon the 18th.
      "2026-12-18, rhian", "2026-12-24, rhian",
      // Handover day: the incoming parent has it.
      "2026-12-25, simon", "2027-01-05, simon",
      // Back to the rota in step: 6 January starts Rhian's five days, 11 January Simon's two.
      "2027-01-06, rhian", "2027-01-10, rhian", "2027-01-11, simon",
  })
  void followsTheRotaUnderTheHolidays(final String day, final String parent) {
    assertThat(CustodyCalendar.parentOn(LocalDate.parse(day), DECEMBER))
        .contains("simon".equals(parent) ? SIMON : RHIAN);
  }

  @Test
  void nobodyBeforeTheRotaStartsOrAfterItEnds() {
    final CalendarEvent bounded = rota("2026-11-30", "2026-12-13", block(SIMON, 7),
        block(RHIAN, 7));
    assertThat(CustodyCalendar.parentOn(LocalDate.parse("2026-11-29"), List.of(bounded)))
        .isEmpty();
    assertThat(CustodyCalendar.parentOn(LocalDate.parse("2026-12-13"), List.of(bounded)))
        .contains(RHIAN);
    assertThat(CustodyCalendar.parentOn(LocalDate.parse("2026-12-14"), List.of(bounded)))
        .isEmpty();
  }

  @Test
  void newerRotaTakesOverFromItsStart() {
    final CalendarEvent old = rota("2026-09-07", null, block(RHIAN, 7), block(SIMON, 7));
    assertThat(CustodyCalendar.parentOn(LocalDate.parse("2026-11-29"), List.of(old, ROTA)))
        .contains(SIMON);
    assertThat(CustodyCalendar.parentOn(LocalDate.parse("2026-12-02"), List.of(old, ROTA)))
        .contains(RHIAN);
  }

  @Test
  void skippedRotaDayFallsToNobodyButStillNamesItsParentForMove() {
    final CalendarEvent skipping = new CalendarEvent(new ObjectId(), FAMILY, "custody", "Rota",
        day("2026-11-30"), null, null, null, true, null, List.of(), List.of(CHILD), null, null,
        new CalendarEvent.Recurring(Recurrence.ROTA, List.of(), List.of("2026-12-02"),
            ROTA.recurring().rota()), false, null, null, Instant.EPOCH, Instant.EPOCH, null);
    assertThat(CustodyCalendar.parentOn(LocalDate.parse("2026-12-02"), List.of(skipping)))
        .isEmpty();
    assertThat(CustodyCalendar.rotaParentOn(skipping, LocalDate.parse("2026-12-02")))
        .contains(RHIAN);
  }

  @Test
  void readsWeeklyCustodyAndIgnoresOtherEvents() {
    final CalendarEvent weekends = new CalendarEvent(new ObjectId(), FAMILY, "custody",
        "Weekends", day("2026-11-28"), null, null, null, true, RHIAN, List.of(), List.of(CHILD),
        null, null, new CalendarEvent.Recurring("weekly", List.of("saturday", "sunday")), false,
        null, null, Instant.EPOCH, Instant.EPOCH, null);
    final CalendarEvent football = new CalendarEvent(new ObjectId(), FAMILY, "activity",
        "Football", day("2026-12-05"), null, null, null, false, SIMON, List.of(SIMON),
        List.of(CHILD), null, null, null, false, null, null, Instant.EPOCH, Instant.EPOCH, null);
    assertThat(CustodyCalendar.parentOn(LocalDate.parse("2026-12-05"),
        List.of(weekends, football))).contains(RHIAN);
    assertThat(CustodyCalendar.parentOn(LocalDate.parse("2026-12-07"),
        List.of(weekends, football))).isEqualTo(Optional.empty());
  }

  private static CalendarEvent rota(final String start, final String end,
      final CalendarEvent.RotaBlock... blocks) {
    return new CalendarEvent(new ObjectId(), FAMILY, "custody", "Rota", day(start),
        end == null ? null : day(end), null, null, true, null, List.of(), List.of(CHILD), null,
        null, new CalendarEvent.Recurring(Recurrence.ROTA, List.of(), List.of(), List.of(blocks)),
        false, null, null, Instant.EPOCH, Instant.EPOCH, null);
  }

  private static CalendarEvent block(final String start, final String end, final ObjectId who) {
    return new CalendarEvent(new ObjectId(), FAMILY, "custody", "Holiday", day(start), day(end),
        null, null, true, who, List.of(), List.of(CHILD), null, null, null, false, null, null,
        Instant.EPOCH, Instant.EPOCH, null);
  }

  private static CalendarEvent.RotaBlock block(final ObjectId who, final int days) {
    return new CalendarEvent.RotaBlock(who.toHexString(), days);
  }

  private static Instant day(final String value) {
    return LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant();
  }
}
