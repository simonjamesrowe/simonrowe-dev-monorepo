package com.simonrowe.brainwave;

import com.simonrowe.brainwave.Sticker.State;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * How a child is doing at one maths skill: still learning, got, or shiny. As with a
 * {@link Sticker}, nothing they have won is ever taken away.
 *
 * <p>A word is known once it is spelt right, but one right sum can be luck, so a skill takes four
 * right out of the last five, on more than one day.
 *
 * @param recent the last few first goes, oldest first
 * @param gotOn the day it was got, or null
 * @param dueOn when it should come round again
 * @param lastAttempt the attempt this state already includes, so none is counted twice
 */
@Document(MathsProgress.COLLECTION)
public record MathsProgress(@Id String id, String familyId, String childId, String skill,
    State state, List<Go> recent, String gotOn, String dueOn, Instant lastSeenAt,
    String lastAttempt) {

  public static final String COLLECTION = "maths_skills";
  private static final int LOOK_BACK = 5;
  private static final int ENOUGH_RIGHT = 4;
  /** How many right in a row turn a skill shiny, once it has been kept up for long enough. */
  private static final int STILL_RIGHT = 3;

  /** One first go. */
  public record Go(String day, boolean right) {
  }

  static String id(final String childId, final String skill) {
    return childId + ":" + skill;
  }

  static MathsProgress none(final Child child, final String skill) {
    return new MathsProgress(id(child.id(), skill), child.familyId(), child.id(), skill,
        State.NEED, List.of(), null, null, null, null);
  }

  /** The state after a first go. A second go changes nothing. */
  MathsProgress after(final boolean right, final LocalDate today, final Instant now,
      final String attempt) {
    final List<Go> all = new ArrayList<>(recent);
    all.add(new Go(today.toString(), right));
    final List<Go> last = List.copyOf(all.subList(Math.max(0, all.size() - LOOK_BACK),
        all.size()));
    State next = state;
    String got = gotOn;
    if (state == State.NEED && enough(last)) {
      next = State.GOT;
      got = today.toString();
    } else if (state == State.GOT && last.reversed().stream().limit(STILL_RIGHT).allMatch(Go::right)
        && !today.isBefore(LocalDate.parse(gotOn).plusDays(Sticker.SHINY_AFTER_DAYS))) {
      next = State.SHINY;
    }
    return new MathsProgress(id, familyId, childId, skill, next, last, got,
        due(right, next, got, today).toString(), now, attempt);
  }

  private static boolean enough(final List<Go> goes) {
    final List<Go> right = goes.stream().filter(Go::right).toList();
    return right.size() >= ENOUGH_RIGHT && right.stream().map(Go::day).distinct().count() > 1;
  }

  /** Tomorrow while it is being learnt or after a slip, and otherwise when it is next checked. */
  private static LocalDate due(final boolean right, final State state, final String gotOn,
      final LocalDate today) {
    final LocalDate tomorrow = today.plusDays(1);
    if (!right || state == State.NEED) {
      return tomorrow;
    }
    if (state == State.SHINY) {
      return today.plusDays(Sticker.SHINY_CHECK_DAYS);
    }
    final LocalDate check = LocalDate.parse(gotOn).plusDays(Sticker.SHINY_AFTER_DAYS);
    return check.isAfter(tomorrow) ? check : tomorrow;
  }
}
