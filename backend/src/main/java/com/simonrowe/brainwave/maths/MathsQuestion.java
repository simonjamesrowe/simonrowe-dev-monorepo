package com.simonrowe.brainwave.maths;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One question with its answer and how to work it out. Fractions are written {@code {3/4}} in
 * every piece of text, and the browser stacks them.
 *
 * @param choices what to pick from, when it is not typed
 * @param before written in front of the answer box, such as a pound sign
 * @param after written behind it, such as cm
 * @param simplest whether only a fraction in its lowest terms will do
 * @param hint shown after a first go that was wrong
 * @param steps how to work it out, shown once it is over
 * @param layout the written method as it would look on paper, or null
 */
public record MathsQuestion(String text, Picture picture, Ask ask, List<String> choices,
    String before, String after, boolean simplest, String answer, String hint,
    List<String> steps, String layout) {

  private static final Pattern WRITTEN = Pattern.compile("(\\d++)\\s*+/\\s*+(\\d++)");

  /** How it is answered. */
  public enum Ask {
    NUMBER, FRACTION, CHOICE
  }

  /** What was made of an answer. */
  public enum Verdict {
    /** The right amount, but not in the form asked for. It does not use up a go. */
    ALMOST,
    RIGHT, WRONG,
    /** Not a number at all, or not one of the choices. It does not use up a go. */
    UNREADABLE
  }

  static MathsQuestion number(final String text, final Amount answer) {
    return new MathsQuestion(text, null, Ask.NUMBER, List.of(), null, null, false,
        answer.asDecimal(), null, List.of(), null);
  }

  static MathsQuestion number(final String text, final long answer) {
    return number(text, Amount.of(answer));
  }

  static MathsQuestion fraction(final String text, final Amount answer) {
    return new MathsQuestion(text, null, Ask.FRACTION, List.of(), null, null, false,
        answer.asFraction(), null, List.of(), null);
  }

  /** Answered with the fraction as it comes, such as 2/4, though 1/2 is right as well. */
  static MathsQuestion fraction(final String text, final int top, final int bottom) {
    return new MathsQuestion(text, null, Ask.FRACTION, List.of(), null, null, false,
        "{%d/%d}".formatted(top, bottom), null, List.of(), null);
  }

  static MathsQuestion choice(final String text, final String answer,
      final List<String> choices) {
    return new MathsQuestion(text, null, Ask.CHOICE, List.copyOf(choices), null, null, false,
        answer, null, List.of(), null);
  }

  MathsQuestion inSimplestForm() {
    return new MathsQuestion(text, picture, ask, choices, before, after, true, answer, hint,
        steps, layout);
  }

  MathsQuestion showing(final Picture shown) {
    return new MathsQuestion(text, shown, ask, choices, before, after, simplest, answer, hint,
        steps, layout);
  }

  /** An answer in pounds, written with both digits of the pence: 8.50. */
  MathsQuestion pounds() {
    return new MathsQuestion(text, picture, ask, choices, "£", after, simplest,
        answer.matches("\\d+\\.\\d") ? answer + "0" : answer, hint, steps, layout);
  }

  MathsQuestion in(final String unit) {
    return new MathsQuestion(text, picture, ask, choices, before, unit, simplest, answer, hint,
        steps, layout);
  }

  MathsQuestion how(final String firstHint, final String... worked) {
    return new MathsQuestion(text, picture, ask, choices, before, after, simplest, answer,
        firstHint, List.of(worked), layout);
  }

  MathsQuestion laidOut(final String method) {
    return new MathsQuestion(text, picture, ask, choices, before, after, simplest, answer, hint,
        steps, method);
  }

  /** Marks an answer. Any way of writing the same amount is right, as it is in the real test. */
  public Verdict mark(final String typed) {
    if (ask == Ask.CHOICE) {
      return !choices.contains(typed) ? Verdict.UNREADABLE
          : typed.equals(answer) ? Verdict.RIGHT : Verdict.WRONG;
    }
    final Amount given = Amount.read(typed).orElse(null);
    if (given == null) {
      return Verdict.UNREADABLE;
    }
    if (!given.equals(value())) {
      return Verdict.WRONG;
    }
    final boolean asFraction = typed.contains("/");
    if (ask == Ask.NUMBER) {
      return asFraction ? Verdict.ALMOST : Verdict.RIGHT;
    }
    return simplest && !lowest(typed) ? Verdict.ALMOST : Verdict.RIGHT;
  }

  /** What to say about an answer that is right but not in the form asked for. */
  public String almost() {
    return ask == Ask.NUMBER ? "That’s the right amount. Now write it without a fraction."
        : "That’s the right amount. Now write it as a fraction in its simplest form.";
  }

  private Amount value() {
    return Amount.read(answer.replace("{", "").replace("}", "")).orElseThrow();
  }

  /** Whether the fraction typed goes no simpler. The fraction in a mixed number counts too. */
  private static boolean lowest(final String typed) {
    final Matcher written = WRITTEN.matcher(typed);
    return written.find() && Amount.of(Long.parseLong(written.group(1)),
        Long.parseLong(written.group(2))).bottom().longValue()
        == Long.parseLong(written.group(2));
  }

  /** Every piece of text, for a test to look at. */
  List<String> everythingWritten() {
    final List<String> all = new ArrayList<>(steps);
    all.addAll(choices);
    all.add(text);
    all.add(answer);
    all.add(hint);
    return all;
  }
}
