package com.simonrowe.coparent.calendar;

import com.simonrowe.coparent.model.CalendarEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bson.types.ObjectId;

/**
 * Who has the children on a day, read from the family's custody events.
 *
 * <p>Several custody events can cover one day, and one rule settles it: a one-off block beats a
 * repeating one, so a holiday sits on top of the rota without editing it; otherwise the block
 * that started later wins, so on a handover day ("Rhian to the 25th, Simon from the 25th") the
 * incoming parent has the day, and a newer rota supersedes an older one from its start. Ties go
 * to the newer event. The browser applies the same rule ({@code custody.ts}); both are tested
 * against the same December 2026 arrangement.
 *
 * <p>Calendar dates are stored as UTC midnight, so a day is the UTC date of the stored instant.
 */
public final class CustodyCalendar {

  private static final Comparator<Candidate> PRECEDENCE = Comparator
      .comparing((Candidate candidate) -> !candidate.repeating())
      .thenComparing(Candidate::start)
      .thenComparing(candidate -> candidate.event().id(),
          Comparator.nullsFirst(Comparator.naturalOrder()));

  private CustodyCalendar() {
  }

  /** The parent who has the children on {@code day}, or empty when no custody event says. */
  public static Optional<ObjectId> parentOn(
      final LocalDate day, final List<CalendarEvent> events) {
    return events.stream()
        .filter(CalendarEvent::custody)
        .filter(event -> event.deletedAt() == null)
        .map(event -> candidate(event, day))
        .flatMap(Optional::stream)
        .max(PRECEDENCE)
        .map(Candidate::parentId);
  }

  /**
   * The parent a rota gives {@code day}, or empty when the event is not a rota or the day falls
   * outside it. Skipped dates still name their parent, because a schedule change that moves
   * an occurrence needs to know whose day it was.
   */
  public static Optional<ObjectId> rotaParentOn(final CalendarEvent event, final LocalDate day) {
    final CalendarEvent.Recurring recurring = event.recurring();
    if (recurring == null || !Recurrence.ROTA.equals(recurring.frequency())
        || recurring.rotaLength() <= 0 || event.startDate() == null) {
      return Optional.empty();
    }
    final LocalDate start = day(event.startDate());
    if (day.isBefore(start) || (event.endDate() != null && day.isAfter(day(event.endDate())))) {
      return Optional.empty();
    }
    long offset = Math.floorMod(ChronoUnit.DAYS.between(start, day), recurring.rotaLength());
    for (final CalendarEvent.RotaBlock block : recurring.rota()) {
      if (offset < block.days()) {
        return parse(block.parentId());
      }
      offset -= block.days();
    }
    return Optional.empty();
  }

  /** The UTC date of a stored calendar instant. */
  public static LocalDate day(final Instant instant) {
    return instant.atZone(ZoneOffset.UTC).toLocalDate();
  }

  private static Optional<Candidate> candidate(final CalendarEvent event, final LocalDate day) {
    if (event.startDate() == null) {
      return Optional.empty();
    }
    final LocalDate start = day(event.startDate());
    final CalendarEvent.Recurring recurring = event.recurring();
    if (recurring == null) {
      final LocalDate end = event.endDate() == null ? start : day(event.endDate());
      return day.isBefore(start) || day.isAfter(end) || ownParent(event) == null
          ? Optional.empty()
          : Optional.of(new Candidate(event, ownParent(event), false, start));
    }
    if (day.isBefore(start)
        || (event.endDate() != null && day.isAfter(day(event.endDate())))
        || recurring.excludedDates().contains(day.toString())) {
      return Optional.empty();
    }
    final Optional<ObjectId> parent = switch (recurring.frequency()) {
      case Recurrence.ROTA -> rotaParentOn(event, day);
      case "daily" -> Optional.ofNullable(ownParent(event));
      case "weekly" -> weeklyOn(recurring, start, day) ? Optional.ofNullable(ownParent(event))
          : Optional.empty();
      default -> Optional.empty();
    };
    return parent.map(id -> new Candidate(event, id, true, start));
  }

  // The browser repeats a weekly event on its listed days, or on its start's weekday when it
  // lists none.
  private static boolean weeklyOn(
      final CalendarEvent.Recurring recurring, final LocalDate start, final LocalDate day) {
    final String weekday = day.getDayOfWeek().name().toLowerCase(Locale.ROOT);
    return recurring.days().isEmpty()
        ? day.getDayOfWeek() == start.getDayOfWeek()
        : recurring.days().contains(weekday);
  }

  // A custody block names its parent in parentId; older ones sometimes only in parentIds.
  private static ObjectId ownParent(final CalendarEvent event) {
    return event.parentId() != null ? event.parentId()
        : event.parentIds().isEmpty() ? null : event.parentIds().getFirst();
  }

  private static Optional<ObjectId> parse(final String hex) {
    return hex != null && ObjectId.isValid(hex) ? Optional.of(new ObjectId(hex)) : Optional.empty();
  }

  private record Candidate(CalendarEvent event, ObjectId parentId, boolean repeating,
      LocalDate start) {
  }
}
