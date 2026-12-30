package com.simonrowe.brainwave;

import com.simonrowe.brainwave.SkillRound.Item;
import com.simonrowe.brainwave.Sticker.State;
import com.simonrowe.brainwave.skills.Skill;
import com.simonrowe.brainwave.skills.SkillQuestion;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

/**
 * Chooses what a maths round asks. No database or clock, so it can be read and tested in one
 * place. Questions are made up as they are needed, so there is always another round.
 */
final class SkillPlanner {

  static final int SKILLS = 3;
  static final int EACH = 2;
  /** Skills to go over leave room for something new, so practice never turns into only one. */
  private static final int AGAIN = 2;
  /** A skill with few different questions could otherwise be asked for ever. */
  private static final int TRIES = 50;

  private SkillPlanner() {
  }

  /** Two each of three skills, or a whole round of the one the child chose. */
  static List<Item> practice(final List<Skill> all, final Map<String, SkillProgress> known,
      final Set<String> seen, final Skill chosen, final LocalDate today, final Random random) {
    final List<Skill> skills = new ArrayList<>(
        chosen == null ? mixture(all, known, today) : List.of(chosen));
    // Everything that needs the notepad comes together, at the end.
    skills.sort(Comparator.comparing(Skill::notepad));
    return items(skills, known, seen, SKILLS * EACH / skills.size(), random);
  }

  /** The short test: one of each kind of question, in the order they are taught. */
  static List<Item> test(final List<Skill> all, final Map<String, SkillProgress> known,
      final Set<String> seen, final Random random) {
    return items(all.stream().filter(Skill::tested).toList(), known, seen, 1, random);
  }

  static List<Skill> mixture(final List<Skill> all, final Map<String, SkillProgress> known,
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

  static boolean due(final SkillProgress progress, final LocalDate today) {
    return progress != null && progress.dueOn().compareTo(today.toString()) <= 0;
  }

  /** The first of every strand, then the second of every strand, so the first week is varied. */
  private static List<Skill> unseen(final List<Skill> all,
      final Map<String, SkillProgress> known) {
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

  /**
   * So many questions on each skill.
   *
   * @param seen questions asked lately, which are used again only when there are no others
   */
  static List<Item> items(final List<Skill> skills, final Map<String, SkillProgress> known,
      final Set<String> seen, final int each, final Random random) {
    final List<Item> items = new ArrayList<>();
    final Set<String> asked = new HashSet<>(seen);
    for (final Skill skill : skills) {
      final SkillProgress progress = known.get(skill.key());
      final boolean harder = progress != null && progress.state() != State.NEED;
      for (int made = 0; made < each; made++) {
        SkillQuestion question = skill.ask(random, harder);
        for (int tries = 0; tries < TRIES
            && (asked.contains(question.inWords()) || in(items, question)); tries++) {
          question = skill.ask(random, harder);
        }
        // Everything has been asked lately, so at least do not ask one twice in this round.
        for (int tries = 0; tries < TRIES && in(items, question); tries++) {
          question = skill.ask(random, harder);
        }
        items.add(new Item(skill.key(), question));
        asked.add(question.inWords());
      }
    }
    return items;
  }

  private static boolean in(final List<Item> items, final SkillQuestion question) {
    return items.stream().map(Item::question).anyMatch(asked ->
        asked.inWords().equals(question.inWords())
            || asked.text().equals(question.text()) && asked.answer().equals(question.answer())
                && Objects.equals(asked.passage(), question.passage())
                && Objects.equals(asked.picture(), question.picture()));
  }
}
