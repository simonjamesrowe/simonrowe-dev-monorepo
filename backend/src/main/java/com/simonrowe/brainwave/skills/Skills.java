package com.simonrowe.brainwave.skills;

import java.util.List;
import java.util.stream.Stream;

/** Every maths and grammar skill: one list for Years 3 and 4, and one for Years 5 and 6. */
public final class Skills {

  private Skills() {
  }

  /** In the order they are shown, a strand at a time. */
  public static List<Skill> maths(final int year) {
    return year <= 4 ? LowerMaths.SKILLS : UpperMaths.SKILLS;
  }

  /** In the order they are shown, a strand at a time. */
  public static List<Skill> grammar(final int year) {
    return year <= 4 ? GrammarBook.LOWER : GrammarBook.UPPER;
  }

  /** Looked for in every year, because a child can move up with a round half played. */
  public static Skill named(final String key) {
    return Stream.of(LowerMaths.SKILLS, UpperMaths.SKILLS, GrammarBook.LOWER, GrammarBook.UPPER)
        .flatMap(List::stream).filter(skill -> skill.key().equals(key)).findFirst().orElseThrow();
  }
}
