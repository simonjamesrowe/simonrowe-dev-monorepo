package com.simonrowe.brainwave;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Chooses what to read and what to ask about it. A person reads every story first, so new ones can
 * run short: they are rationed, and then stories come round again with different questions. There
 * is always something to read once one story has been approved.
 */
final class StoryPlanner {

  /** New stories a child is offered in a week. */
  static final int NEW_A_WEEK = 3;
  /** Questions asked in one reading. */
  static final int ASKED = 4;
  /** Long enough to come to a story afresh. */
  private static final int FORGOTTEN_DAYS = 21;
  /** A question answered right is left alone for this long, unless nothing else is left. */
  private static final int REST_DAYS = 14;

  private StoryPlanner() {
  }

  /** The last first go at one question, and whether any first go at it was ever right. */
  record Asked(LocalDate day, Instant at, boolean right, boolean everRight) {
  }

  /** What a child has done with one story. */
  record Past(LocalDate firstRead, Instant lastRead, Map<Integer, Asked> asked) {

    boolean finished(final Story story) {
      return story.asked().stream().allMatch(question -> got(question.number()));
    }

    boolean got(final int number) {
      return asked.containsKey(number) && asked.get(number).everRight();
    }

    boolean unasked(final Story story) {
      return story.asked().stream().anyMatch(each -> !asked.containsKey(each.number()));
    }
  }

  /** What a child has done with each story, from their first goes, oldest first. */
  static Map<String, Past> past(final List<ReadingAttempt> firstGoes) {
    final Map<String, Past> past = new HashMap<>();
    for (final ReadingAttempt go : firstGoes) {
      final LocalDate day = LocalDate.parse(go.day());
      final Past held = past.get(go.storyId());
      final Map<Integer, Asked> asked = held == null ? new HashMap<>() : held.asked();
      final Asked before = asked.get(go.number());
      asked.put(go.number(), new Asked(day, go.at(), go.right(),
          go.right() || before != null && before.everRight()));
      past.put(go.storyId(), new Past(held == null ? day : held.firstRead(), go.at(), asked));
    }
    return past;
  }

  /** The new stories left for this week, in order. {@code stories} is in the order to offer. */
  static List<Story> fresh(final List<Story> stories, final Map<String, Past> past,
      final LocalDate today) {
    final LocalDate monday = SchoolDay.weekOf(today);
    final long started = past.values().stream()
        .filter(each -> !each.firstRead().isBefore(monday)).count();
    return stories.stream().filter(story -> !past.containsKey(story.id()))
        .limit(Math.max(0, NEW_A_WEEK - started)).toList();
  }

  /**
   * The story to read next: a new one, then one from long enough ago to come to afresh, then one
   * with questions not yet asked, and always the one read longest ago first.
   */
  static Optional<Story> next(final List<Story> stories, final Map<String, Past> past,
      final LocalDate today) {
    final Collection<Story> fresh = fresh(stories, past, today);
    if (!fresh.isEmpty()) {
      return fresh.stream().findFirst();
    }
    return stories.stream().filter(story -> past.containsKey(story.id()))
        .min(Comparator.<Story>comparingInt(story -> {
          final Past held = past.get(story.id());
          final LocalDate read = held.lastRead().atZone(SchoolDay.LONDON).toLocalDate();
          return !read.isAfter(today.minusDays(FORGOTTEN_DAYS)) ? 0 : held.unasked(story) ? 1 : 2;
        }).thenComparing(story -> past.get(story.id()).lastRead()));
  }

  /**
   * The questions for one reading, in the story's own order: those never asked, then those missed
   * last time, then those answered longest ago.
   */
  static List<StoryQuestion> questions(final Story story, final Past past,
      final LocalDate today) {
    final Map<Integer, Asked> asked = past == null ? Map.of() : past.asked();
    return story.asked().stream()
        .sorted(Comparator.<StoryQuestion>comparingInt(question ->
                rank(asked.get(question.number()), today))
            .thenComparing(question -> asked.containsKey(question.number())
                ? asked.get(question.number()).at() : Instant.MIN)
            .thenComparingInt(StoryQuestion::number))
        .limit(ASKED).sorted(Comparator.comparingInt(StoryQuestion::number)).toList();
  }

  private static int rank(final Asked asked, final LocalDate today) {
    if (asked == null) {
      return 0;
    }
    if (!asked.right()) {
      return 1;
    }
    return asked.day().isAfter(today.minusDays(REST_DAYS)) ? 3 : 2;
  }
}
