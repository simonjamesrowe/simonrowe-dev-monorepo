package com.simonrowe.brainwave;

import com.simonrowe.brainwave.MathsRound.Item;
import com.simonrowe.brainwave.Sticker.State;
import com.simonrowe.brainwave.maths.MathsQuestion;
import com.simonrowe.brainwave.maths.Skill;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Chooses what a maths round asks. No database or clock, so it can be read and tested in one
 * place. Questions are made up as they are needed, so there is always another round.
 */
final class MathsPlanner {

  static final int SKILLS = 3;
  static final int EACH = 2;
  /** Skills to go over leave room for something new, so practice never turns into only one. */
  private static final int AGAIN = 2;
  /** A skill with few different questions could otherwise be asked for ever. */
  private static final int TRIES = 50;

  private MathsPlanner() {
  }

  /** Two each of three skills, or a whole round of the one the child chose. */
  static List<Item> practice(final List<Skill> all, final Map<String, MathsProgress> known,
      final Skill chosen, final LocalDate today, final Random random) {
    final List<Skill> skills = new ArrayList<>(
        chosen == null ? mixture(all, known, today) : List.of(chosen));
    // Everything that needs the notepad comes together, at the end.
    skills.sort(Comparator.comparing(Skill::notepad));
    return items(skills, known, SKILLS * EACH / skills.size(), random);
  }

  /** The arithmetic test: one of each kind of sum, in the order they are taught. */
  static List<Item> test(final List<Skill> all, final Map<String, MathsProgress> known,
      final Random random) {
    return items(all.stream().filter(Skill::arithmetic).toList(), known, 1, random);
  }

  static List<Skill> mixture(final List<Skill> all, final Map<String, MathsProgress> known,
      final LocalDate today) {
    final List<Skill> due = all.stream().filter(skill -> due(known.get(skill.key()), today))
        .sorted(Comparator.comparing(skill -> known.get(skill.key()).dueOn())).toList();
    final List<Skill> longestAgo = all.stream().filter(skill -> known.containsKey(skill.key()))
        .sorted(Comparator.comparing(skill -> known.get(skill.key()).lastSeenAt())).toList();
    final Set<Skill> chosen = new LinkedHashSet<>(due.subList(0, Math.min(AGAIN, due.size())));
    add(chosen, unseen(all, known));
    add(chosen, due);
    add(chosen, longestAgo);
    return List.copyOf(chosen);
  }

  static boolean due(final MathsProgress progress, final LocalDate today) {
    return progress != null && progress.dueOn().compareTo(today.toString()) <= 0;
  }

  /** The first of every strand, then the second of every strand, so the first week is varied. */
  private static List<Skill> unseen(final List<Skill> all,
      final Map<String, MathsProgress> known) {
    final Map<String, Integer> strands = new HashMap<>();
    final Map<Skill, Integer> place = new HashMap<>();
    all.forEach(skill -> place.put(skill, strands.merge(skill.strand(), 1, Integer::sum)));
    return all.stream().filter(skill -> !known.containsKey(skill.key()))
        .sorted(Comparator.comparing(place::get)).toList();
  }

  private static void add(final Set<Skill> chosen, final Collection<Skill> more) {
    more.stream().limit(SKILLS).forEach(skill -> {
      if (chosen.size() < SKILLS) {
        chosen.add(skill);
      }
    });
  }

  private static List<Item> items(final List<Skill> skills,
      final Map<String, MathsProgress> known, final int each, final Random random) {
    final List<Item> items = new ArrayList<>();
    for (final Skill skill : skills) {
      final MathsProgress progress = known.get(skill.key());
      final boolean harder = progress != null && progress.state() != State.NEED;
      final int until = items.size() + each;
      for (int tries = 0; items.size() < until; tries++) {
        final MathsQuestion question = skill.ask(random, harder);
        if (tries >= TRIES || items.stream().noneMatch(item -> same(item, question))) {
          items.add(new Item(skill.key(), question));
        }
      }
    }
    return items;
  }

  private static boolean same(final Item item, final MathsQuestion question) {
    return item.question().text().equals(question.text())
        && item.question().answer().equals(question.answer());
  }
}
