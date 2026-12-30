package com.simonrowe.brainwave.skills;

import java.util.Random;

/**
 * One thing to be able to do, from the National Curriculum, and how to make questions on it.
 *
 * @param key never changed: a child's progress is stored against it
 * @param strand the part of the curriculum it belongs to
 * @param name what a child sees
 * @param notepad whether it needs working out on paper
 * @param tested whether it is asked in the short test
 */
public record Skill(String key, String strand, String name, boolean notepad, boolean tested,
    Maker maker) {

  /** Makes a question. The harder ones are for a child who has got the skill already. */
  @FunctionalInterface
  interface Maker {
    SkillQuestion make(Dice dice, boolean harder);
  }

  static Skill head(final String key, final String strand, final String name,
      final Maker maker) {
    return new Skill(key, strand, name, false, false, maker);
  }

  static Skill notepad(final String key, final String strand, final String name,
      final Maker maker) {
    return new Skill(key, strand, name, true, false, maker);
  }

  /** Whether it is asked on the arithmetic paper rather than the reasoning ones. */
  Skill inTest() {
    return new Skill(key, strand, name, notepad, true, maker);
  }

  public SkillQuestion ask(final Random random, final boolean harder) {
    return maker.make(new Dice(random), harder);
  }
}
