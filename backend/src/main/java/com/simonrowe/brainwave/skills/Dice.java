package com.simonrowe.brainwave.skills;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;

/** Picks the numbers for a question. */
final class Dice {

  private static final int TRIES = 200;
  private final Random random;

  Dice(final Random random) {
    this.random = random;
  }

  /** Any whole number from one to the other, both included. */
  int from(final int low, final int high) {
    return random.nextInt(low, high + 1);
  }

  /**
   * The same, but only one that will do. It looks at random a few times and then takes the first
   * there is, so it always ends.
   */
  int from(final int low, final int high, final IntPredicate suits) {
    return IntStream.concat(random.ints(TRIES, low, high + 1), IntStream.rangeClosed(low, high))
        .filter(suits).findFirst().orElseThrow(() ->
            new IllegalStateException("Nothing suits from %d to %d".formatted(low, high)));
  }

  boolean either() {
    return random.nextBoolean();
  }

  @SafeVarargs
  final <T> T one(final T... of) {
    return of[random.nextInt(of.length)];
  }

  <T> List<T> shuffled(final Collection<T> all) {
    final List<T> mixed = new ArrayList<>(all);
    Collections.shuffle(mixed, random);
    return mixed;
  }

  /** The answer among the first few wrong ones that differ from it and each other, mixed up. */
  List<String> among(final String answer, final int wrong, final List<String> others) {
    final Set<String> all = new LinkedHashSet<>(List.of(answer));
    for (final String other : others) {
      if (all.size() <= wrong) {
        all.add(other);
      }
    }
    return shuffled(all);
  }
}
