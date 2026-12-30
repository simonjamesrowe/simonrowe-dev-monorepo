package com.simonrowe.brainwave;

import com.simonrowe.brainwave.skills.Skill;
import com.simonrowe.brainwave.skills.Skills;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;
import java.util.stream.Stream;

/**
 * A subject made of skills. Maths and grammar are played by the same rules in {@link SkillGame},
 * and each keeps its own rounds, answers and progress.
 */
public enum Course {
  MATHS(Subject.MATHS, Skills::maths),
  GRAMMAR(Subject.GRAMMAR, Skills::grammar);

  private final Subject subject;
  private final String key;
  private final IntFunction<List<Skill>> skills;

  Course(final Subject subject, final IntFunction<List<Skill>> skills) {
    this.subject = subject;
    this.key = subject.name().toLowerCase(Locale.UK);
    this.skills = skills;
  }

  Subject subject() {
    return subject;
  }

  /** What its points and its web address are called. */
  String key() {
    return key;
  }

  String rounds() {
    return key + "_rounds";
  }

  String attempts() {
    return key + "_attempts";
  }

  String progress() {
    return key + "_skills";
  }

  /** The skills for a school year, in the order they are shown. */
  List<Skill> skills(final int year) {
    return skills.apply(year);
  }

  /** The collections holding a row's child in {@code childId}. */
  static List<String> byChild() {
    return Stream.of(values()).flatMap(course -> Stream.of(course.attempts(), course.progress()))
        .toList();
  }
}
