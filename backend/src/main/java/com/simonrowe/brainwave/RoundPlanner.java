package com.simonrowe.brainwave;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Chooses the words for a round. No database, clock or model, so the order children get words in
 * can be read and tested in one place.
 *
 * <p>The order was set by Simon: this week's school words, then words to go over again, then the
 * school's statutory list, then extra words without end. When even those are finished, the words
 * seen longest ago come round again, so a round is never empty.
 */
public final class RoundPlanner {

  /** Why a word was chosen, shown to the child. */
  public enum Why {
    SCHOOL, AGAIN, LIST, EXTRA, KEEP
  }

  /** What the child asked for. */
  public enum Focus {
    NEXT, SCHOOL, AGAIN, NEW
  }

  /**
   * Everything the choice depends on.
   *
   * @param school this week's school words, in the order given out
   * @param statutory the statutory words for the child's years, in list order
   * @param extras extra words, best first
   * @param stickers what the child knows, by word
   */
  record Known(LocalDate today, List<String> school, List<String> statutory, List<String> extras,
      Map<String, Sticker> stickers) {
  }

  private RoundPlanner() {
  }

  static List<Round.Item> plan(final Known known, final Focus focus, final int size) {
    final Map<String, Why> chosen = new LinkedHashMap<>();
    if (focus == Focus.SCHOOL) {
      add(chosen, known.school(), Why.SCHOOL, size);
    }
    if (focus == Focus.AGAIN) {
      add(chosen, due(known), Why.AGAIN, size);
      add(chosen, longestAgo(known), Why.KEEP, size);
    }
    if (focus == Focus.NEW) {
      add(chosen, unseen(known.extras(), known), Why.EXTRA, size);
    }
    add(chosen, schoolNeeded(known), Why.SCHOOL, size);
    add(chosen, due(known), Why.AGAIN, size);
    add(chosen, unseen(known.statutory(), known), Why.LIST, size);
    add(chosen, unseen(known.extras(), known), Why.EXTRA, size);
    add(chosen, longestAgo(known), Why.KEEP, size);
    // Only on a first day with almost nothing loaded: better a repeat than an empty round.
    add(chosen, known.school(), Why.SCHOOL, size);
    return chosen.entrySet().stream()
        .map(entry -> new Round.Item(entry.getKey(), entry.getValue())).toList();
  }

  /**
   * A test in the shape of the Year 6 one: words from the lists, met or not, in no order. About a
   * third are ones the child has met, so it measures what stuck as well as what is new.
   */
  static List<Round.Item> test(final Known known, final int size, final Random random) {
    final List<String> met = new ArrayList<>(known.stickers().keySet());
    met.retainAll(allOf(known));
    Collections.shuffle(met, random);
    final List<String> fresh = new ArrayList<>(unseen(allOf(known), known));
    Collections.shuffle(fresh, random);
    final Map<String, Why> chosen = new LinkedHashMap<>();
    add(chosen, met, Why.KEEP, size / 3);
    add(chosen, fresh, Why.LIST, size);
    add(chosen, met, Why.KEEP, size);
    final List<Round.Item> items = new ArrayList<>();
    chosen.forEach((word, why) -> items.add(new Round.Item(word, why)));
    Collections.shuffle(items, random);
    return items;
  }

  private static List<String> allOf(final Known known) {
    final List<String> words = new ArrayList<>(known.statutory());
    words.addAll(known.extras());
    return words;
  }

  /** This week's words not spelt right first go today. Each one is practised every day it is. */
  static List<String> schoolNeeded(final Known known) {
    return known.school().stream().filter(word -> {
      final Sticker sticker = known.stickers().get(word);
      return sticker == null || !known.today().toString().equals(sticker.lastRightOn());
    }).toList();
  }

  /** Missed words and two-week checks that have come round, longest waiting first. */
  static List<String> due(final Known known) {
    return known.stickers().values().stream()
        .filter(sticker -> sticker.dueOn() != null
            && sticker.dueOn().compareTo(known.today().toString()) <= 0)
        .sorted(Comparator.comparing(Sticker::dueOn).thenComparing(Sticker::wordId))
        .map(Sticker::wordId).toList();
  }

  /** Words never met. One missed today is due tomorrow, so it is not offered as new. */
  static List<String> unseen(final Collection<String> words, final Known known) {
    return words.stream().filter(word -> !known.stickers().containsKey(word)).toList();
  }

  private static List<String> longestAgo(final Known known) {
    return known.stickers().values().stream()
        .sorted(Comparator.comparing(Sticker::lastSeenAt).thenComparing(Sticker::wordId))
        .map(Sticker::wordId).toList();
  }

  private static void add(final Map<String, Why> chosen, final Collection<String> words,
      final Why why, final int size) {
    for (final String word : new ArrayList<>(words)) {
      if (chosen.size() >= size) {
        return;
      }
      chosen.putIfAbsent(word, why);
    }
  }
}
