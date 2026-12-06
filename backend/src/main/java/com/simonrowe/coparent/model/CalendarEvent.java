package com.simonrowe.coparent.model;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** Family calendar event, including optional recurrence metadata. */
@Document("events")
public record CalendarEvent(
    @Id ObjectId id,
    ObjectId familyId,
    String type,
    String title,
    Instant startDate,
    Instant endDate,
    String startTime,
    String endTime,
    boolean allDay,
    ObjectId parentId,
    List<ObjectId> parentIds,
    List<ObjectId> childIds,
    String location,
    String notes,
    Recurring recurring,
    // True when parentIds were filled in from whoever has the children that day rather than
    // chosen by a person, so a change of custody re-marks the event. Null on events saved
    // before this existed; those count as chosen unless they name nobody.
    Boolean parentsFromCustody,
    ObjectId assistantActionId,
    Instant deletedAt,
    Instant createdAt,
    Instant updatedAt,
    // True when a parent marked the event "Only parents can see this": family viewers never see
    // it. Null on events saved before viewers existed, which means visible. Never true on a
    // custody block, because hiding one would tell a viewer the wrong parent has the children.
    Boolean parentsOnly
) {
  public CalendarEvent {
    parentIds = parentIds == null ? List.of() : List.copyOf(parentIds);
    childIds = childIds == null ? List.of() : List.copyOf(childIds);
  }

  /**
   * Whether this event is marked with whoever has the children rather than a parent somebody
   * chose. An event saved before marking existed counts only while it names nobody. The
   * browser's {@code markedFromCustody} in {@code custody.ts} applies the same rule.
   */
  public boolean markedFromCustody() {
    return !custody() && (Boolean.TRUE.equals(parentsFromCustody)
        || (parentsFromCustody == null && parentIds.isEmpty()));
  }

  /** Whether only parents may see this event. */
  public boolean hiddenFromViewers() {
    return Boolean.TRUE.equals(parentsOnly);
  }

  /** Whether this is a custody block rather than something the children do. */
  public boolean custody() {
    return type != null && "custody".equalsIgnoreCase(type.trim());
  }

  /**
   * How an event repeats. {@code excludedDates} are {@code YYYY-MM-DD} dates on which a single
   * occurrence is skipped (a cancelled week) without touching the rest of the series.
   *
   * <p>A custody {@code rota} repeats {@code rota}'s blocks in order from the event's start
   * date: Simon 2 days, Rhian 2, Simon 5, Rhian 5 is a fourteen-day cycle. Each day is an
   * occurrence belonging to its block's parent; {@code days} is unused.
   */
  public record Recurring(
      String frequency, List<String> days, List<String> excludedDates, List<RotaBlock> rota) {
    public Recurring {
      days = days == null ? List.of() : List.copyOf(days);
      excludedDates = excludedDates == null ? List.of()
          : excludedDates.stream().filter(Objects::nonNull).distinct().sorted().toList();
      rota = rota == null ? List.of() : rota.stream().filter(Objects::nonNull).toList();
    }

    public Recurring(
        final String frequency, final List<String> days, final List<String> excludedDates) {
      this(frequency, days, excludedDates, List.of());
    }

    public Recurring(final String frequency, final List<String> days) {
      this(frequency, days, List.of(), List.of());
    }

    /** Days in one turn of the rota, or zero when this is not a rota. */
    public int rotaLength() {
      return rota.stream().mapToInt(RotaBlock::days).sum();
    }
  }

  /**
   * One parent's turn in a custody rota. The parent is a hex id rather than an ObjectId because
   * the recurrence travels to the browser as it is stored.
   */
  public record RotaBlock(String parentId, int days) {
  }
}
